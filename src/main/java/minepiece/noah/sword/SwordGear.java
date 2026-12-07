package minepiece.noah.sword;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import minepiece.noah.MinePiece;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Équipement de l'épéiste : trois emplacements de sabre (les vrais objets, voir SwordData.SLOTS), styles appris, et
 * machine à états du dégainage (DrawState). Tout est décidé ici, côté serveur ; le client ne fait qu'envoyer « touche
 * G » ou des clics dans la fenêtre d'équipement (SwordGearMenu) et dessine ce que le serveur synchronise.
 *
 * Règles :
 *  - seuls les objets du tag minepiece:equipable_swords vont dans les emplacements ;
 *  - l'équipement ne change que sabres rangés (SHEATHED) : jamais pendant un dégainage ou une attaque ;
 *  - dégainer demande une main droite libre (le serveur sélectionne une case vide de la barre rapide, sinon refus), et
 *    la seconde main libre en Nitoryu / Santoryu ; un sabre « seul » (Yoru, Kiribachi...) n'autorise que l'Ittoryu ;
 *    prendre un objet en main pendant que les sabres sont sortis les fait rengainer ;
 *  - sabres sortis : le coup normal (clic gauche) utilise le VRAI sabre principal (dégâts, vitesse, enchantements,
 *    usure : PlayerSwordMixin.getWeaponItem) ; ses modificateurs d'attributs s'appliquent tant qu'il est en main ;
 *  - les techniques d'épéiste ne passent QUE par les sabres équipés (SwordTechniques) ;
 *  - n'importe quel joueur peut porter et dégainer UN sabre ; les styles (Ittoryu, Nitoryu, Santoryu) et leurs
 *    techniques sont réservés au style de combat « Épéiste » (fiche du joueur) et doivent être appris. L'Ittoryu est
 *    connu d'office par tout épéiste ; Nitoryu et Santoryu s'apprennent (/sabres apprendre en attendant les maîtres).
 */
public final class SwordGear {
	private SwordGear() {}

	/** Sabres qui peuvent aller dans les emplacements (data/minepiece/tags/item/equipable_swords.json). */
	public static final TagKey<Item> EQUIPABLE = TagKey.create(Registries.ITEM, MinePiece.id("equipable_swords"));

	/** Modificateurs d'attributs du sabre principal appliqués par joueur pendant qu'il est dégainé. */
	private static final Map<UUID, List<Applied>> APPLIED = new HashMap<>();
	/** Technique à lancer dès que le dégainage automatique est fini (SwordTechniques). */
	private static final Map<UUID, Consumer<ServerPlayer>> QUEUED = new HashMap<>();

	private record Applied(Holder<Attribute> attribute, Identifier id) {}

	public static void init() {
		SwordData.init();
		ServerTickEvents.END_SERVER_TICK.register(SwordGear::tick);
		// Respawn : avec keepInventory les sabres suivent le joueur ; sans, ils sont déjà tombés au sol (dropOnDeath)
		// et la liste est vide. Retour de l'End (alive) : tout suit.
		ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
			SwordData.Slots slots = oldPlayer.getAttached(SwordData.SLOTS);
			if (slots != null) {
				newPlayer.setAttached(SwordData.SLOTS, slots);
				oldPlayer.removeAttached(SwordData.SLOTS);
			}
			newPlayer.removeAttached(SwordData.DRAW);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer p = handler.getPlayer();
			removeModifiers(p);
			QUEUED.remove(p.getUUID());
			p.removeAttached(SwordData.DRAW);   // une déconnexion pendant une animation = sabres rangés
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> handler.getPlayer().removeAttached(SwordData.DRAW));
		SwordNet.init();
		SwordCommands.init();
		SwordTechniques.init();
		minepiece.noah.sword.tech.TechRunner.init();
	}

	// ------------------------------------------------------------------ lecture

	public static SwordData.Slots slots(Player p) {
		SwordData.Slots s = p.getAttached(SwordData.SLOTS);
		return s == null ? SwordData.Slots.EMPTY : s;
	}

	public static SwordData.Draw draw(Player p) {
		SwordData.Draw d = p.getAttached(SwordData.DRAW);
		return d == null ? SwordData.Draw.SHEATHED : d;
	}

	public static DrawState state(Player p) {
		return draw(p).drawState();
	}

	public static SwordData.Mastery mastery(Player p) {
		SwordData.Mastery m = p.getAttached(SwordData.MASTERY);
		return m == null ? SwordData.Mastery.NONE : m;
	}

	public static boolean canEquip(ItemStack stack) {
		return !stack.isEmpty() && stack.is(EQUIPABLE);
	}

	/** L'équipement ne peut changer que sabres rangés. */
	public static boolean locked(Player p) {
		return state(p) != DrawState.SHEATHED;
	}

	/** Style de combat « Épéiste » sur la fiche du joueur. */
	public static boolean isSwordsman(Player p) {
		PlayerProfile profile = p.getAttached(ModAttachments.PROFILE);
		return profile != null && profile.combatStyle() == CombatStyle.SWORDSMAN;
	}

	/** Style maîtrisé : épéiste, et appris (l'Ittoryu est connu d'office par les épéistes). */
	public static boolean knows(Player p, SwordStyle style) {
		return isSwordsman(p) && (style == SwordStyle.ITTORYU || mastery(p).knows(style));
	}

	/** Style maîtrisé ET assez de sabres équipés. */
	public static boolean usable(Player p, SwordStyle style) {
		return style != null && knows(p, style) && slots(p).count() >= style.swords
				&& SwordProfiles.styleAllowed(slots(p).held(style.swords), style);
	}

	/** Style utilisé pour dégainer : celui choisi s'il est utilisable, sinon le plus grand utilisable, sinon null. */
	public static SwordStyle activeStyle(Player p) {
		SwordStyle chosen = SwordStyle.byId(mastery(p).selected());
		if (usable(p, chosen)) return chosen;
		SwordStyle best = null;
		for (SwordStyle s : SwordStyle.values()) if (usable(p, s)) best = s;
		return best;
	}

	/** Les sabres tenus en ce moment (main droite, main gauche, bouche), vide si rangés. */
	public static List<ItemStack> drawnSwords(Player p) {
		SwordData.Draw d = draw(p);
		SwordStyle style = d.swordStyle();
		if (style == null || !d.drawState().inHands()) return List.of();
		return slots(p).held(style.swords);
	}

	/** Sabre principal tenu (main droite), ou EMPTY si rangé. Utilisé pour le coup normal (PlayerSwordMixin). */
	public static ItemStack drawnPrimary(Player p) {
		List<ItemStack> l = drawnSwords(p);
		return l.isEmpty() ? ItemStack.EMPTY : l.get(0);
	}

	/** Cette pile est-elle l'un des sabres équipés (même objet en mémoire) ? */
	public static boolean isGearStack(Player p, ItemStack stack) {
		for (ItemStack s : slots(p).stacks()) if (s == stack && !s.isEmpty()) return true;
		return false;
	}

	// ------------------------------------------------------------------ écriture

	/** Remplace les emplacements (synchronise à tous les clients). */
	public static void setSlots(Player p, SwordData.Slots slots) {
		p.setAttached(SwordData.SLOTS, slots);
	}

	public static void setMastery(Player p, SwordData.Mastery m) {
		p.setAttached(SwordData.MASTERY, m);
	}

	private static void setDraw(ServerPlayer p, DrawState state, SwordStyle style, boolean iai) {
		if (state == DrawState.SHEATHED) {
			p.removeAttached(SwordData.DRAW);
		} else {
			p.setAttached(SwordData.DRAW, new SwordData.Draw(state.ordinal(), style == null ? -1 : style.ordinal(),
					p.level().getGameTime(), iai));
		}
	}

	/** Sabre retiré de son emplacement et rendu à l'inventaire (bouton « retirer ») ; false si l'inventaire est plein. */
	public static boolean unequipToInventory(ServerPlayer p, int slot) {
		if (locked(p)) return false;
		SwordData.Slots s = slots(p);
		ItemStack stack = s.get(slot);
		if (stack.isEmpty()) return false;
		if (p.getInventory().getFreeSlot() < 0) return false;
		setSlots(p, s.with(slot, ItemStack.EMPTY));
		if (!p.getInventory().add(stack)) {
			// impossible en pratique (une case libre vient d'être vue) : on remet le sabre à sa place
			setSlots(p, slots(p).with(slot, stack));
			return false;
		}
		return true;
	}

	/** Change le style choisi (bouton de la fenêtre) : seulement un style maîtrisé. */
	public static void selectStyle(ServerPlayer p, SwordStyle style) {
		if (style != null && !knows(p, style)) return;
		setMastery(p, mastery(p).select(style));
	}

	// ------------------------------------------------------------------ dégainer / rengainer

	/** Touche G : dégaine avec le style actif, ou rengaine. */
	public static void toggle(ServerPlayer p) {
		DrawState st = state(p);
		if (st == DrawState.DRAWN) {
			startSheathe(p);
		} else if (st == DrawState.SHEATHED) {
			startDraw(p, null, false);
		}
		// DRAWING, SHEATHING, ATTACKING : transition incompatible, on ignore
	}

	/**
	 * Dégaine. style null = style actif (ou un seul sabre si le joueur ne maîtrise aucun style). iai = dégainage éclair
	 * (technique Iai). @return true si le dégainage a commencé.
	 */
	public static boolean startDraw(ServerPlayer p, SwordStyle style, boolean iai) {
		if (state(p) != DrawState.SHEATHED || !p.isAlive() || p.isSpectator()) return false;
		if (style == null) style = activeStyle(p);
		if (style == null) style = SwordStyle.ITTORYU;   // porter un sabre ne demande aucun style
		if (!canDraw(p, style)) return false;
		setDraw(p, DrawState.DRAWING, style, iai);
		ServerLevel level = (ServerLevel) p.level();
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.7F, 1.6F);
		return true;
	}

	/**
	 * Le joueur peut-il sortir les sabres de ce style (sabres équipés, style maîtrisé, sabres compatibles, mains
	 * libres) ? Explique le refus au joueur. Utilisé par le dégainage et par les techniques Iai, qui dégainent elles-mêmes.
	 */
	public static boolean canDraw(ServerPlayer p, SwordStyle style) {
		SwordData.Slots s = slots(p);
		if (s.count() == 0) {
			p.sendOverlayMessage(Component.literal("§7Aucun sabre équipé (inventaire, onglet Sabres)"));
			return false;
		}
		if (transformed(p)) {
			p.sendOverlayMessage(Component.literal("§7Impossible de dégainer sous cette forme"));
			return false;
		}
		if (s.count() < style.swords) return false;
		if (style.swords > 1 && !knows(p, style)) {
			p.sendOverlayMessage(Component.literal("§7Style non maîtrisé : " + style.displayName));
			return false;
		}
		if (!SwordProfiles.styleAllowed(s.held(style.swords), style)) {
			p.sendOverlayMessage(Component.literal("§7Un de ces sabres se manie seul (Ittoryu)"));
			return false;
		}
		if (style.swords >= 2 && !p.getOffhandItem().isEmpty()) {
			p.sendOverlayMessage(Component.literal("§7Libère ta seconde main pour dégainer en " + style.displayName));
			return false;
		}
		if (!freeMainHand(p)) {
			p.sendOverlayMessage(Component.literal("§7Libère une case de ta barre rapide pour dégainer"));
			return false;
		}
		return true;
	}

	/** Rengaine (animation, puis claquement de la garde à la fin). */
	public static boolean startSheathe(ServerPlayer p) {
		SwordData.Draw d = draw(p);
		if (d.drawState() != DrawState.DRAWN) return false;
		removeModifiers(p);
		setDraw(p, DrawState.SHEATHING, d.swordStyle(), false);
		return true;
	}

	/** Range tout de suite, sans animation (transformation, mort, sabre brisé...). Aucun objet ne bouge. */
	public static void sheatheNow(ServerPlayer p) {
		removeModifiers(p);
		QUEUED.remove(p.getUUID());
		if (p.hasAttached(SwordData.DRAW)) p.removeAttached(SwordData.DRAW);
	}

	/** Début / fin d'une technique (ATTACKING) : l'équipement reste verrouillé, les sabres restent en main. */
	public static void beginAttack(ServerPlayer p) {
		SwordData.Draw d = draw(p);
		if (d.drawState() == DrawState.DRAWN) setDraw(p, DrawState.ATTACKING, d.swordStyle(), false);
	}

	/**
	 * Début d'une technique (TechRunner) : ATTACKING avec le style. Depuis DRAWN, ou depuis SHEATHED pour une technique
	 * Iai (le dégainage fait partie de son animation : les sabres sortent de leurs vrais fourreaux).
	 */
	public static void beginTechnique(ServerPlayer p, SwordStyle style) {
		QUEUED.remove(p.getUUID());
		setDraw(p, DrawState.ATTACKING, style, false);
	}

	/** Fin d'une technique : sabres rengainés (technique Iai qui finit au fourreau) ou de nouveau en main. */
	public static void endTechnique(ServerPlayer p, boolean sheathed) {
		SwordData.Draw d = draw(p);
		if (d.drawState() != DrawState.ATTACKING) return;
		if (sheathed) {
			removeModifiers(p);
			p.removeAttached(SwordData.DRAW);
		} else {
			setDraw(p, DrawState.DRAWN, d.swordStyle(), false);
			applyModifiers(p);
		}
	}

	public static void endAttack(ServerPlayer p) {
		SwordData.Draw d = draw(p);
		if (d.drawState() == DrawState.ATTACKING) {
			p.setAttached(SwordData.DRAW, new SwordData.Draw(DrawState.DRAWN.ordinal(), d.style(), p.level().getGameTime(), false));
		}
	}

	/** Lance l'action dès que les sabres sont en main (dégainage automatique avant une technique). */
	static void queue(ServerPlayer p, Consumer<ServerPlayer> action) {
		QUEUED.put(p.getUUID(), action);
	}

	/** Technique à lancer dès que le dégainage automatique est fini (TechRunner). */
	public static void queueTechnique(ServerPlayer p, Consumer<ServerPlayer> action) {
		queue(p, action);
	}

	/**
	 * Main droite libre pour dégainer : déjà vide, ou une case vide de la barre rapide est sélectionnée (le client
	 * est prévenu). false si la barre rapide est pleine.
	 */
	private static boolean freeMainHand(ServerPlayer p) {
		if (p.getMainHandItem().isEmpty()) return true;
		Inventory inv = p.getInventory();
		for (int i = 0; i < Inventory.getSelectionSize(); i++) {
			if (inv.getItem(i).isEmpty()) {
				inv.setSelectedSlot(i);
				p.connection.send(new ClientboundSetHeldSlotPacket(i));
				return true;
			}
		}
		return false;
	}

	/** Forme Zoan (hybride ou bête) : pas de sabre en main, les fourreaux restent équipés. */
	public static boolean transformed(Player p) {
		var g = p.getAttached(ModAttachments.GIRAFFE);
		if (g != null && g.form() != minepiece.noah.ability.giraffe.GiraffeAnim.HUMAN) return true;
		var ph = p.getAttached(ModAttachments.PHOENIX);
		if (ph != null && ph.form() != minepiece.noah.ability.phoenix.PhoenixAnim.HUMAN) return true;
		var n = p.getAttached(minepiece.noah.ability.neko.NekoState.TYPE);
		return n != null && n.form() != minepiece.noah.ability.neko.NekoForms.HUMAN;
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			cleanBroken(p);
			SwordData.Draw d = p.getAttached(SwordData.DRAW);
			if (d == null) continue;
			DrawState st = d.drawState();
			SwordStyle style = d.swordStyle();
			long age = p.level().getGameTime() - d.since();
			if (!p.isAlive() || style == null || transformed(p) || slots(p).count() < style.swords) {
				sheatheNow(p);
				continue;
			}
			switch (st) {
				case DRAWING -> {
					if (age >= SwordTimings.draw(style, d.iai())) {
						p.setAttached(SwordData.DRAW, new SwordData.Draw(DrawState.DRAWN.ordinal(), d.style(), p.level().getGameTime(), false));
						applyModifiers(p);
						Consumer<ServerPlayer> q = QUEUED.remove(p.getUUID());
						if (q != null) q.accept(p);
					}
				}
				case SHEATHING -> {
					// claquement de chaque garde contre l'embouchure de son fourreau, au tick où l'animation l'y amène
					SwordMoves.Anim anim = sheatheAnim(p, style);
					for (int c : anim.clicks()) {
						if (age == Math.round(c * SwordTimings.sheathe(style) / (float) anim.ticks())) click(p);
					}
					if (age >= SwordTimings.sheathe(style)) {
						p.removeAttached(SwordData.DRAW);
						if (anim.clicks().length == 0) click(p);
					}
				}
				case DRAWN -> {
					// un objet pris en main (molette, ramassage, seconde main en Nitoryu / Santoryu) : les sabres rentrent au fourreau
					if (!p.getMainHandItem().isEmpty() || (style.swords >= 2 && !p.getOffhandItem().isEmpty())) startSheathe(p);
				}
				default -> {
				}
			}
		}
	}

	/** Animation de rangement jouée par les clients (mêmes tables) : celle de l'arme portée dans le dos pour Yoru & co. */
	static SwordMoves.Anim sheatheAnim(Player p, SwordStyle style) {
		List<ItemStack> held = slots(p).held(1);
		boolean back = style == SwordStyle.ITTORYU && !held.isEmpty() && "back".equals(SwordProfiles.of(held.get(0)).drawAnimation());
		if (back) return SwordMoves.BACK_SHEATHE;
		return switch (style) {
			case ITTORYU -> SwordMoves.ITTORYU_SHEATHE;
			case NITORYU -> SwordMoves.NITORYU_SHEATHE;
			case SANTORYU -> SwordMoves.SANTORYU_SHEATHE;
		};
	}

	/** Claquement sec d'une garde contre l'embouchure du fourreau. */
	private static void click(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		level.playSound(null, p.getX(), p.getY() + 1.0, p.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.45F, 1.9F);
		level.playSound(null, p.getX(), p.getY() + 1.0, p.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.6F, 1.5F);
	}

	/** Sabre brisé (usure) : la case est vidée proprement et le client prévenu ; jamais de pile « vide » gardée. */
	private static void cleanBroken(ServerPlayer p) {
		SwordData.Slots s = p.getAttached(SwordData.SLOTS);
		if (s == null) return;
		boolean changed = false;
		List<ItemStack> l = new ArrayList<>(s.stacks());
		for (int i = 0; i < l.size(); i++) {
			ItemStack st = l.get(i);
			if (st != ItemStack.EMPTY && st.isEmpty()) {
				l.set(i, ItemStack.EMPTY);
				changed = true;
			}
		}
		if (changed) {
			removeModifiers(p);
			setSlots(p, SwordData.Slots.of(l));
			p.sendOverlayMessage(Component.literal("§cTon sabre s'est brisé"));
			if (state(p).inHands()) applyModifiers(p);   // le tick suivant range tout si le style n'a plus assez de sabres
		}
	}

	/**
	 * Usure visible : après un coup qui a abîmé un sabre équipé, les clients reçoivent la nouvelle durabilité.
	 * Appelé par PlayerSwordMixin après chaque attaque au corps à corps avec un sabre sorti.
	 */
	public static void resync(Player p) {
		SwordData.Slots s = p.getAttached(SwordData.SLOTS);
		if (s != null) setSlots(p, SwordData.Slots.of(s.stacks()));
	}

	// ------------------------------------------------------------------ attributs du sabre en main

	/** Applique les modificateurs « main principale » du sabre principal dégainé (dégâts, vitesse...). */
	private static void applyModifiers(ServerPlayer p) {
		removeModifiers(p);
		ItemStack sword = drawnPrimary(p);
		if (sword.isEmpty()) return;
		List<Applied> list = new ArrayList<>();
		ItemAttributeModifiers mods = sword.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		int[] k = {0};
		mods.forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
			AttributeInstance inst = p.getAttribute(attr);
			if (inst == null) return;
			Identifier id = MinePiece.id("drawn_sword/" + k[0]++);
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, mod.amount(), mod.operation()));
			list.add(new Applied(attr, id));
		});
		// enchantements à effet d'attribut sur la main principale (rares sur une arme, mais respectés)
		EnchantmentHelper.forEachModifier(sword, EquipmentSlot.MAINHAND, (attr, mod) -> {
			AttributeInstance inst = p.getAttribute(attr);
			if (inst == null) return;
			Identifier id = MinePiece.id("drawn_sword/" + k[0]++);
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, mod.amount(), mod.operation()));
			list.add(new Applied(attr, id));
		});
		APPLIED.put(p.getUUID(), list);
	}

	private static void removeModifiers(Player p) {
		List<Applied> list = APPLIED.remove(p.getUUID());
		if (list == null) return;
		for (Applied a : list) {
			AttributeInstance inst = p.getAttribute(a.attribute());
			if (inst != null) inst.removeModifier(a.id());
		}
	}

	// ------------------------------------------------------------------ mort

	/**
	 * Mort sans keepInventory (appelé par PlayerSwordMixin, au même moment que la chute de l'inventaire) : les sabres
	 * tombent au sol comme le reste ; ceux maudits de disparition disparaissent. Les emplacements sont vidés.
	 */
	public static void dropOnDeath(ServerPlayer p, ServerLevel level) {
		sheatheNow(p);
		if (level.getGameRules().get(GameRules.KEEP_INVENTORY)) return;
		SwordData.Slots s = p.getAttached(SwordData.SLOTS);
		if (s == null) return;
		p.removeAttached(SwordData.SLOTS);
		for (ItemStack st : s.stacks()) {
			if (st.isEmpty()) continue;
			if (EnchantmentHelper.has(st, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
			p.drop(st, true, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
