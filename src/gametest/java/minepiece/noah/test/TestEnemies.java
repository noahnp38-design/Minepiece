package minepiece.noah.test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Attaques ennemies pour les tests (un seul vrai joueur en solo) : un faux joueur, placé en "from" et tourné vers
 * "towards", lance un Hiken (Mera Mera no Mi) ou un Pheasant Beak (Hie Hie no Mi). Les méthodes de lancement sont internes
 * aux fruits : elles sont appelées par réflexion, exactement comme en jeu, sans rien changer à leur code.
 */
final class TestEnemies {
	private TestEnemies() {}

	private static FakePlayer enemy(ServerLevel level, String name, DevilFruit fruit, Vec3 from, Vec3 towards) {
		FakePlayer f = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes(("minepiece-test-" + name).getBytes()), name));
		f.setAttached(ModAttachments.FRUIT, fruit);
		Vec3 d = towards.subtract(from.add(0, f.getEyeHeight(), 0));
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
		f.setPos(from.x, from.y, from.z);
		f.setYRot(yaw);
		f.setXRot(pitch);
		f.setYHeadRot(yaw);
		f.yHeadRotO = yaw;
		f.yRotO = yaw;
		f.xRotO = pitch;
		return f;
	}

	/** Hiken lancé par un faux utilisateur du Mera Mera no Mi. */
	static void hiken(ServerLevel level, Vec3 from, Vec3 towards) {
		try {
			ServerPlayer f = enemy(level, "Ace", DevilFruit.MERA_MERA_NO_MI, from, towards);
			Method punch = Class.forName("minepiece.noah.ability.mera.Hiken").getDeclaredMethod("punch", ServerPlayer.class, ServerLevel.class);
			punch.setAccessible(true);
			punch.invoke(null, f, level);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Pheasant Beak (charge 0..1) lancé par un faux utilisateur du Hie Hie no Mi. */
	@SuppressWarnings("unchecked")
	static void pheasant(ServerLevel level, Vec3 from, Vec3 towards, double charge) {
		try {
			ServerPlayer f = enemy(level, "Aokiji", DevilFruit.HIE_HIE_NO_MI, from, towards);
			Class<?> pb = Class.forName("minepiece.noah.ability.PheasantBeak");
			Class<?> castCls = Class.forName("minepiece.noah.ability.PheasantBeak$Cast");
			Constructor<?> ctor = castCls.getDeclaredConstructor(ServerLevel.class, ServerPlayer.class);
			ctor.setAccessible(true);
			Object c = ctor.newInstance(level, f);
			Field ch = castCls.getDeclaredField("charge");
			ch.setAccessible(true);
			ch.setDouble(c, charge);
			Method launch = pb.getDeclaredMethod("launch", ServerPlayer.class, castCls);
			launch.setAccessible(true);
			launch.invoke(null, f, c);
			Field casts = pb.getDeclaredField("CASTS");
			casts.setAccessible(true);
			((List<Object>) casts.get(null)).add(c);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}
}
