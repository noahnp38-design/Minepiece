package minepiece.noah.sword.tech;

import java.util.List;

import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Paquets des techniques d'épéiste. Le client ne fait que demander (choix des 4 techniques) ; tout le reste vient du
 * serveur : lancement d'une technique (animation + effets, rejoué par TOUS les clients qui voient le joueur avec les
 * mêmes ticks), lames d'air (départ et fin), effets ponctuels, recharges et réglages.
 */
public final class TechNet {
	private TechNet() {}

	/** Drapeaux de Haki d'un lancement : Armement actif, Haki des Rois (éclairs noirs et rouges). */
	public static final int F_ARMAMENT = 1, F_KING = 2, F_COMBO = 4;

	/** Client -> serveur : équiper la technique id (ou "" pour vider) à la touche slot du style. */
	public record LoadoutPayload(int style, int slot, String id) implements CustomPacketPayload {
		public static final Type<LoadoutPayload> TYPE = new Type<>(MinePiece.id("sword_tech_loadout"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LoadoutPayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, LoadoutPayload::style, ByteBufCodecs.VAR_INT, LoadoutPayload::slot,
				ByteBufCodecs.STRING_UTF8, LoadoutPayload::id, LoadoutPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Serveur -> clients : le joueur entity lance la technique tech au temps de jeu start (graine seed pour les effets,
	 * flags F_*). yaw = direction du corps au lancement. tech vide : technique interrompue.
	 */
	public record PlayPayload(int entity, String tech, long start, int seed, int flags, float yaw) implements CustomPacketPayload {
		public static final Type<PlayPayload> TYPE = new Type<>(MinePiece.id("sword_tech_play"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PlayPayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, PlayPayload::entity, ByteBufCodecs.STRING_UTF8, PlayPayload::tech,
				ByteBufCodecs.VAR_LONG, PlayPayload::start, ByteBufCodecs.INT, PlayPayload::seed,
				ByteBufCodecs.VAR_INT, PlayPayload::flags, ByteBufCodecs.FLOAT, PlayPayload::yaw, PlayPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> clients : départ d'une lame d'air (le client la simule et la dessine). */
	public record BladePayload(int id, int owner, String tech, int shot, double x, double y, double z, float dx, float dy, float dz,
			float speed, float range, float size, float roll, int seed, int flags) implements CustomPacketPayload {
		public static final Type<BladePayload> TYPE = new Type<>(MinePiece.id("sword_tech_blade"));
		public static final StreamCodec<RegistryFriendlyByteBuf, BladePayload> CODEC = StreamCodec.of((buf, p) -> {
			buf.writeVarInt(p.id);
			buf.writeVarInt(p.owner);
			buf.writeUtf(p.tech);
			buf.writeVarInt(p.shot);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.dx);
			buf.writeFloat(p.dy);
			buf.writeFloat(p.dz);
			buf.writeFloat(p.speed);
			buf.writeFloat(p.range);
			buf.writeFloat(p.size);
			buf.writeFloat(p.roll);
			buf.writeInt(p.seed);
			buf.writeVarInt(p.flags);
		}, buf -> new BladePayload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readDouble(), buf.readDouble(),
				buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readInt(), buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> clients : fin d'une lame (mur, cible, portée) au point x y z ; hit = a touché une cible. */
	public record BladeEndPayload(int id, double x, double y, double z, boolean hit) implements CustomPacketPayload {
		public static final Type<BladeEndPayload> TYPE = new Type<>(MinePiece.id("sword_tech_blade_end"));
		public static final StreamCodec<RegistryFriendlyByteBuf, BladeEndPayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, BladeEndPayload::id, ByteBufCodecs.DOUBLE, BladeEndPayload::x, ByteBufCodecs.DOUBLE, BladeEndPayload::y,
				ByteBufCodecs.DOUBLE, BladeEndPayload::z, ByteBufCodecs.BOOL, BladeEndPayload::hit, BladeEndPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Serveur -> clients : effet ponctuel (impact sur une cible, étincelles d'une parade, coupe retardée...) : kind
	 * (SwordFx), position, direction, taille, drapeaux de Haki.
	 */
	public record FxPayload(String kind, double x, double y, double z, float dx, float dy, float dz, float size, int flags) implements CustomPacketPayload {
		public static final Type<FxPayload> TYPE = new Type<>(MinePiece.id("sword_tech_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, FxPayload> CODEC = StreamCodec.of((buf, p) -> {
			buf.writeUtf(p.kind);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.dx);
			buf.writeFloat(p.dy);
			buf.writeFloat(p.dz);
			buf.writeFloat(p.size);
			buf.writeVarInt(p.flags);
		}, buf -> new FxPayload(buf.readUtf(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readFloat(), buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> joueur : recharge de la technique tech (ticks restants, durée totale). */
	public record CooldownPayload(String tech, int remaining, int total) implements CustomPacketPayload {
		public static final Type<CooldownPayload> TYPE = new Type<>(MinePiece.id("sword_tech_cooldown"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CooldownPayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, CooldownPayload::tech, ByteBufCodecs.VAR_INT, CooldownPayload::remaining,
				ByteBufCodecs.VAR_INT, CooldownPayload::total, CooldownPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> joueur : réglages du serveur (niveau, dégâts, recharge, endurance de chaque technique). */
	public record TuningPayload(List<SwordTechs.Tuning> list) implements CustomPacketPayload {
		public static final Type<TuningPayload> TYPE = new Type<>(MinePiece.id("sword_tech_tuning"));
		private static final StreamCodec<FriendlyByteBuf, SwordTechs.Tuning> ONE = StreamCodec.of((buf, t) -> {
			buf.writeUtf(t.id());
			buf.writeVarInt(t.level());
			buf.writeFloat(t.damage());
			buf.writeVarInt(t.cooldown());
			buf.writeFloat(t.stamina());
		}, buf -> new SwordTechs.Tuning(buf.readUtf(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(), buf.readFloat()));
		public static final StreamCodec<RegistryFriendlyByteBuf, TuningPayload> CODEC = ONE.apply(ByteBufCodecs.list())
				.map(TuningPayload::new, TuningPayload::list).cast();

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(LoadoutPayload.TYPE, LoadoutPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PlayPayload.TYPE, PlayPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BladePayload.TYPE, BladePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BladeEndPayload.TYPE, BladeEndPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FxPayload.TYPE, FxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CooldownPayload.TYPE, CooldownPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TuningPayload.TYPE, TuningPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LoadoutPayload.TYPE, (payload, context) -> {
			SwordStyle style = SwordStyle.byId(payload.style());
			if (style != null) SwordSkills.equip(context.player(), style, payload.slot(), payload.id());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer p = handler.getPlayer();
			ServerPlayNetworking.send(p, new TuningPayload(SwordTechs.tunings()));
			TechRunner.sendAllCooldowns(p);
		});
	}

	// ------------------------------------------------------------------ envoi

	/** À tous ceux qui voient l'entité, et à elle-même si c'est un joueur. */
	static void around(Entity e, CustomPacketPayload payload) {
		for (ServerPlayer sp : PlayerLookup.tracking(e)) ServerPlayNetworking.send(sp, payload);
		if (e instanceof ServerPlayer self) ServerPlayNetworking.send(self, payload);
	}

	/** À tous les joueurs à moins de 96 blocs du point. */
	static void around(ServerLevel level, Vec3 at, CustomPacketPayload payload) {
		for (ServerPlayer sp : PlayerLookup.around(level, at, 96.0)) ServerPlayNetworking.send(sp, payload);
	}

	public static void fx(ServerLevel level, String kind, Vec3 at, Vec3 dir, float size, int flags) {
		around(level, at, new FxPayload(kind, at.x, at.y, at.z, (float) dir.x, (float) dir.y, (float) dir.z, size, flags));
	}
}
