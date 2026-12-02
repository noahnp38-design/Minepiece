package minepiece.noah.world.arlong;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

import minepiece.noah.MinePiece;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Données de l'île d'Arlong Park (256 x 256 blocs, 112 de haut), construite par tools/MakeArlongPark.java. Même format
 * que celles de Shells Town (minepiece/structures/arlong_park.bin) : palette + une colonne de chunk compressée par tuile
 * 16 x 16, indices sur 16 bits ; chaque chunk ne décompresse que sa propre colonne pendant la génération.
 * Dans le fichier : y = 0 au fond, eau jusqu'à y = ArlongPark.FILE_WATER_TOP (niveau de la mer - 1), l'île au-dessus.
 */
public final class ArlongParkData {
	private static final String RESOURCE = "/minepiece/structures/arlong_park.bin";
	private static volatile ArlongParkData instance;

	public final int tilesX;
	public final int tilesZ;
	/** Décalage vertical du premier niveau stocké (dans le fichier d'origine). */
	public final int yMin;
	public final int height;
	private final BlockState[] palette;
	private final byte[][] tiles;

	private ArlongParkData(int tilesX, int tilesZ, int yMin, int height, BlockState[] palette, byte[][] tiles) {
		this.tilesX = tilesX;
		this.tilesZ = tilesZ;
		this.yMin = yMin;
		this.height = height;
		this.palette = palette;
		this.tiles = tiles;
	}

	/** Données chargées (une seule fois) ; null si le fichier est absent ou abîmé. */
	public static ArlongParkData get() {
		ArlongParkData d = instance;
		if (d == null) {
			synchronized (ArlongParkData.class) {
				d = instance;
				if (d == null) {
					d = load();
					instance = d;
				}
			}
		}
		return d.palette.length == 0 ? null : d;
	}

	public int width() {
		return tilesX * 16;
	}

	public int length() {
		return tilesZ * 16;
	}

	public boolean hasTile(int tx, int tz) {
		return tx >= 0 && tz >= 0 && tx < tilesX && tz < tilesZ && tiles[tz * tilesX + tx].length > 0;
	}

	/**
	 * Colonne de chunk décompressée : index = (y * 16 + z) * 16 + x ; null si vide. Indices de palette sur 16 bits
	 * (format version 2 : plus de 256 blocs différents).
	 */
	public short[] tile(int tx, int tz) {
		if (!hasTile(tx, tz)) {
			return null;
		}
		byte[] out = new byte[16 * 16 * height * 2];
		try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(tiles[tz * tilesX + tx]))) {
			int off = 0;
			while (off < out.length) {
				int n = in.read(out, off, out.length - off);
				if (n < 0) {
					break;
				}
				off += n;
			}
		} catch (IOException e) {
			MinePiece.LOGGER.warn("Arlong Park : colonne {} {} illisible.", tx, tz, e);
			return null;
		}
		short[] idx = new short[16 * 16 * height];
		for (int i = 0; i < idx.length; i++) {
			idx[i] = (short) (((out[2 * i] & 0xFF) << 8) | (out[2 * i + 1] & 0xFF));
		}
		return idx;
	}

	public BlockState state(short index) {
		int i = index & 0xFFFF;
		return i < palette.length ? palette[i] : null;
	}

	private static ArlongParkData load() {
		try (InputStream raw = ArlongParkData.class.getResourceAsStream(RESOURCE)) {
			if (raw == null) {
				throw new IOException("ressource absente : " + RESOURCE);
			}
			DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw));
			byte[] magic = new byte[4];
			in.readFully(magic);
			if (magic[0] != 'M' || magic[1] != 'P' || magic[2] != 'S' || magic[3] != 'K') {
				throw new IOException("format inconnu");
			}
			int version = in.readInt();
			if (version != 2) {
				throw new IOException("version " + version + " non gérée");
			}
			int tx = in.readInt();
			int tz = in.readInt();
			int yMin = in.readInt();
			int height = in.readInt();
			int n = in.readInt();
			BlockState[] palette = new BlockState[n];
			for (int i = 0; i < n; i++) {
				palette[i] = parse(in.readUTF());
			}
			byte[][] tiles = new byte[tx * tz][];
			for (int i = 0; i < tiles.length; i++) {
				int len = in.readInt();
				tiles[i] = new byte[len];
				in.readFully(tiles[i]);
			}
			MinePiece.LOGGER.info("Arlong Park chargée : {} x {} colonnes de chunk, {} blocs de haut.", tx, tz, height);
			return new ArlongParkData(tx, tz, yMin, height, palette, tiles);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.error("Arlong Park : impossible de charger les données, génération désactivée.", e);
			return new ArlongParkData(0, 0, 0, 0, new BlockState[0], new byte[0][]);
		}
	}

	/** "minecraft:jungle_leaves[distance=7,persistent=true]" -> état de bloc (air si le bloc n'existe pas). */
	private static BlockState parse(String s) {
		String name = s;
		String props = null;
		int b = s.indexOf('[');
		if (b >= 0 && s.endsWith("]")) {
			name = s.substring(0, b);
			props = s.substring(b + 1, s.length() - 1);
		}
		Identifier id = Identifier.tryParse(name);
		if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
			MinePiece.LOGGER.warn("Arlong Park : bloc inconnu {}, remplacé par de l'air.", s);
			return Blocks.AIR.defaultBlockState();
		}
		BlockState state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
		if (props != null && !props.isEmpty()) {
			for (String kv : props.split(",")) {
				String[] p = kv.split("=", 2);
				if (p.length != 2) {
					continue;
				}
				Property<?> prop = state.getBlock().getStateDefinition().getProperty(p[0].trim());
				if (prop != null) {
					state = with(state, prop, p[1].trim());
				}
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> prop, String value) {
		return prop.getValue(value).map(v -> state.setValue(prop, v)).orElse(state);
	}
}
