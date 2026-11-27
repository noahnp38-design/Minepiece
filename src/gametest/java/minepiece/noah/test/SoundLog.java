package minepiece.noah.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tournage : journal des sons joués par le jeu (voir mixin/TestSoundMixin). Pendant un plan, chaque son est noté avec
 * l'image en cours, le fichier choisi par le jeu, son volume, sa hauteur et sa position ; au montage, la bande-son est
 * reconstruite à partir de ce journal, avec les vrais fichiers sonores du jeu.
 */
public final class SoundLog {
	public static volatile boolean active;
	public static volatile int frame;
	private static final List<String> LINES = new ArrayList<>();

	private SoundLog() {}

	public static synchronized void add(String event, String file, float volume, float pitch, double x, double y, double z, boolean relative,
			boolean linear, boolean looping) {
		if (active) {
			LINES.add(String.format(Locale.ROOT, "%d\t%s\t%s\t%.3f\t%.3f\t%.2f\t%.2f\t%.2f\t%b\t%b\t%b", frame, event, file, volume, pitch, x, y, z,
					relative, linear, looping));
		}
	}

	public static synchronized void start() {
		LINES.clear();
		frame = 0;
		active = true;
	}

	public static synchronized void save(Path file) {
		active = false;
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, LINES);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
}
