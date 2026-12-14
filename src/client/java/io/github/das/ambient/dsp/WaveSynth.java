package io.github.das.ambient.dsp;

import io.github.das.ambient.world.SurfaceMaterial;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * Generates 16-bit PCM buffers in memory for looping beds and short transients.
 * Keeping synthesis at 22.05 kHz keeps startup allocation under a couple of megabytes.
 */
public final class WaveSynth {
	public static final int SAMPLE_RATE = 22050;

	private WaveSynth() {
	}

	public static ByteBuffer toPcm16(float[] samples) {
		ByteBuffer buf = ByteBuffer.allocateDirect(samples.length * 2).order(ByteOrder.nativeOrder());
		for (float s : samples) {
			float clamped = Math.max(-0.98f, Math.min(0.98f, s));
			short pcm = (short) Math.round(clamped * 32767.0f);
			buf.putShort(pcm);
		}
		buf.flip();
		return buf;
	}

	private static void crossfadeLoop(float[] data, int fadeSamples) {
		int len = data.length;
		int f = Math.min(fadeSamples, len / 6);
		for (int i = 0; i < f; i++) {
			float t = (float) i / f;
			float a = data[i];
			float b = data[len - f + i];
			data[i] = a * t + b * (1.0f - t);
			data[len - f + i] = b * (1.0f - t) + a * t;
		}
	}

	private static float[] pinkNoise(int length, long seed) {
		Random rng = new Random(seed);
		float[] out = new float[length];
		float b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
		for (int i = 0; i < length; i++) {
			float w = rng.nextFloat() * 2.0f - 1.0f;
			b0 = 0.99886f * b0 + w * 0.0555179f;
			b1 = 0.99332f * b1 + w * 0.0750759f;
			b2 = 0.96900f * b2 + w * 0.1538520f;
			b3 = 0.86650f * b3 + w * 0.3104856f;
			b4 = 0.55000f * b4 + w * 0.5329522f;
			b5 = -0.7616f * b5 - w * 0.0168980f;
			out[i] = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f) * 0.11f;
			b6 = w * 0.115926f;
		}
		return out;
	}

	private static void biquadBandpass(float[] buf, float centerHz, float q) {
		double w0 = 2.0 * Math.PI * centerHz / SAMPLE_RATE;
		double alpha = Math.sin(w0) / (2.0 * q);
		double cosW0 = Math.cos(w0);
		double b0 = alpha;
		double b1 = 0.0;
		double b2 = -alpha;
		double a0 = 1.0 + alpha;
		double a1 = -2.0 * cosW0;
		double a2 = 1.0 - alpha;

		double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
		for (int i = 0; i < buf.length; i++) {
			double x0 = buf[i];
			double y0 = (b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
			x2 = x1;
			x1 = x0;
			y2 = y1;
			y1 = y0;
			buf[i] = (float) y0;
		}
	}

	private static void onePoleLowpass(float[] buf, float cutoffHz) {
		double rc = 1.0 / (2.0 * Math.PI * cutoffHz);
		double dt = 1.0 / SAMPLE_RATE;
		float alpha = (float) (dt / (rc + dt));
		float prev = 0.0f;
		for (int i = 0; i < buf.length; i++) {
			prev = prev + alpha * (buf[i] - prev);
			buf[i] = prev;
		}
	}

	private static void normalize(float[] buf, float peak) {
		float max = 1e-6f;
		for (float v : buf) {
			float a = Math.abs(v);
			if (a > max) max = a;
		}
		float scale = peak / max;
		for (int i = 0; i < buf.length; i++) {
			buf[i] *= scale;
		}
	}

	public static ByteBuffer synthWindBed(long seed, boolean whistleLayer) {
		int len = SAMPLE_RATE * 6;
		float[] base = pinkNoise(len, seed);
		float[] whistle = pinkNoise(len, seed ^ 0x51a3fL);
		onePoleLowpass(base, whistleLayer ? 540.0f : 310.0f);
		biquadBandpass(whistle, whistleLayer ? 720.0f : 430.0f, whistleLayer ? 5.2f : 3.4f);

		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float gust = 0.72f + 0.28f * (float) Math.sin(2.0 * Math.PI * t / 6.0)
					+ 0.14f * (float) Math.sin(2.0 * Math.PI * t / 3.0 + 1.1);
			out[i] = (base[i] * 0.85f + whistle[i] * (whistleLayer ? 0.65f : 0.25f)) * gust;
		}
		crossfadeLoop(out, SAMPLE_RATE / 2);
		normalize(out, 0.72f);
		return toPcm16(out);
	}

	public static ByteBuffer synthCaveDrone() {
		int len = SAMPLE_RATE * 5;
		float[] noise = pinkNoise(len, 9011L);
		onePoleLowpass(noise, 145.0f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float sub = (float) (Math.sin(2.0 * Math.PI * 52.0 * t) * 0.22
					+ Math.sin(2.0 * Math.PI * 78.5 * t) * 0.12);
			float swell = 0.75f + 0.25f * (float) Math.sin(2.0 * Math.PI * t / 5.0);
			out[i] = (noise[i] * 1.4f + sub) * swell;
		}
		crossfadeLoop(out, SAMPLE_RATE / 2);
		normalize(out, 0.60f);
		return toPcm16(out);
	}

	public static ByteBuffer synthUnderwaterHydrophone() {
		int len = SAMPLE_RATE * 4;
		float[] noise = pinkNoise(len, 4421L);
		onePoleLowpass(noise, 190.0f);
		Random rng = new Random(4422L);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float pressure = (float) Math.sin(2.0 * Math.PI * 64.0 * t) * 0.15f;
			out[i] = noise[i] * 1.3f + pressure;
		}
		// Scatter a handful of soft rising micro-bubbles inside the loop
		for (int b = 0; b < 9; b++) {
			int start = rng.nextInt(len - 1400);
			float f0 = 320.0f + rng.nextFloat() * 280.0f;
			int dur = 750 + rng.nextInt(500);
			for (int j = 0; j < dur; j++) {
				float u = (float) j / dur;
				float env = (float) Math.sin(Math.PI * u) * (1.0f - 0.3f * u);
				double freq = f0 + u * 260.0;
				out[start + j] += (float) Math.sin(2.0 * Math.PI * freq * j / SAMPLE_RATE) * env * 0.09f;
			}
		}
		crossfadeLoop(out, SAMPLE_RATE / 3);
		normalize(out, 0.62f);
		return toPcm16(out);
	}

	public static ByteBuffer synthRoofRain(boolean metallicOrGlass) {
		int len = SAMPLE_RATE * 4;
		float[] noise = pinkNoise(len, metallicOrGlass ? 7701L : 7702L);
		onePoleLowpass(noise, metallicOrGlass ? 1350.0f : 620.0f);
		Random rng = new Random(metallicOrGlass ? 7703L : 7704L);
		float[] out = new float[len];
		System.arraycopy(noise, 0, out, 0, len);
		int drops = metallicOrGlass ? 90 : 65;
		for (int d = 0; d < drops; d++) {
			int start = rng.nextInt(len - 500);
			float f = metallicOrGlass ? (900.0f + rng.nextFloat() * 1400.0f) : (260.0f + rng.nextFloat() * 340.0f);
			int dur = 200 + rng.nextInt(260);
			for (int j = 0; j < dur; j++) {
				float env = (float) Math.exp(-j * 9.0 / dur);
				out[start + j] += (float) Math.sin(2.0 * Math.PI * f * j / SAMPLE_RATE) * env * 0.14f;
			}
		}
		crossfadeLoop(out, SAMPLE_RATE / 3);
		normalize(out, 0.65f);
		return toPcm16(out);
	}

	public static ByteBuffer synthThermalCrackle() {
		int len = SAMPLE_RATE * 4;
		float[] rumble = pinkNoise(len, 6611L);
		onePoleLowpass(rumble, 160.0f);
		Random rng = new Random(6612L);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			out[i] = rumble[i] * 1.2f;
		}
		for (int c = 0; c < 48; c++) {
			int pos = rng.nextInt(len - 320);
			int dur = 60 + rng.nextInt(180);
			float amp = 0.25f + rng.nextFloat() * 0.45f;
			for (int j = 0; j < dur; j++) {
				float env = (float) Math.exp(-j * 11.0 / dur);
				out[pos + j] += (rng.nextFloat() * 2.0f - 1.0f) * env * amp;
			}
		}
		crossfadeLoop(out, SAMPLE_RATE / 3);
		normalize(out, 0.68f);
		return toPcm16(out);
	}

	public static ByteBuffer synthElectricalHum() {
		int len = SAMPLE_RATE * 2;
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float v = (float) (Math.sin(2.0 * Math.PI * 60.0 * t) * 0.45
					+ Math.sin(2.0 * Math.PI * 120.0 * t) * 0.30
					+ Math.sin(2.0 * Math.PI * 180.0 * t) * 0.12
					+ Math.sin(2.0 * Math.PI * 240.0 * t) * 0.05);
			out[i] = v;
		}
		normalize(out, 0.50f);
		return toPcm16(out);
	}

	public static ByteBuffer synthPortalWarble() {
		int len = SAMPLE_RATE * 4;
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			double lfo = Math.sin(2.0 * Math.PI * 1.5 * t) * 9.0;
			double v = Math.sin(2.0 * Math.PI * (146.8 + lfo) * t) * 0.35
					+ Math.sin(2.0 * Math.PI * (220.0 - lfo * 0.7) * t) * 0.28
					+ Math.sin(2.0 * Math.PI * (293.6 + lfo * 1.3) * t) * 0.16;
			out[i] = (float) v;
		}
		crossfadeLoop(out, SAMPLE_RATE / 4);
		normalize(out, 0.55f);
		return toPcm16(out);
	}

	public static ByteBuffer synthAbyssalHum() {
		int len = SAMPLE_RATE * 5;
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			double beat = 0.65 + 0.35 * Math.sin(2.0 * Math.PI * 0.4 * t);
			double v = (Math.sin(2.0 * Math.PI * 41.2 * t) * 0.55
					+ Math.sin(2.0 * Math.PI * 42.1 * t) * 0.45
					+ Math.sin(2.0 * Math.PI * 82.4 * t) * 0.18) * beat;
			out[i] = (float) v;
		}
		crossfadeLoop(out, SAMPLE_RATE / 3);
		normalize(out, 0.58f);
		return toPcm16(out);
	}

	public static ByteBuffer synthCampfirePad() {
		int len = SAMPLE_RATE * 6;
		float[] out = new float[len];
		// Soft warm major-9 chord pad (C3, G3, D4, E4)
		double[] freqs = {130.81, 196.00, 293.66, 329.63};
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			double sum = 0.0;
			for (int k = 0; k < freqs.length; k++) {
				double swell = 0.72 + 0.28 * Math.sin(2.0 * Math.PI * (t / 6.0) + k * 1.3);
				sum += Math.sin(2.0 * Math.PI * freqs[k] * t) * swell * (0.30 / (1.0 + 0.25 * k));
			}
			out[i] = (float) sum;
		}
		crossfadeLoop(out, SAMPLE_RATE / 2);
		normalize(out, 0.45f);
		return toPcm16(out);
	}

	public static ByteBuffer synthBiomeBed(int biomeKind) {
		int len = SAMPLE_RATE * 5;
		float[] noise = pinkNoise(len, 1000L + biomeKind * 77L);
		float[] out = new float[len];
		switch (biomeKind) {
			case 1 -> { // Forest leaf canopy rustle
				biquadBandpass(noise, 1150.0f, 1.4f);
				for (int i = 0; i < len; i++) {
					double t = (double) i / SAMPLE_RATE;
					out[i] = noise[i] * (0.65f + 0.35f * (float) Math.sin(2.0 * Math.PI * t / 2.5));
				}
			}
			case 2 -> { // Desert dry sand hiss
				biquadBandpass(noise, 1850.0f, 1.8f);
				System.arraycopy(noise, 0, out, 0, len);
			}
			case 3 -> { // Snowy crystalline frost shimmer
				biquadBandpass(noise, 2400.0f, 3.0f);
				for (int i = 0; i < len; i++) {
					double t = (double) i / SAMPLE_RATE;
					float shimmer = (float) Math.sin(2.0 * Math.PI * 1046.5 * t) * 0.04f
							* (0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * t / 2.5));
					out[i] = noise[i] * 0.7f + shimmer;
				}
			}
			case 5 -> { // Ocean surf wash
				onePoleLowpass(noise, 460.0f);
				for (int i = 0; i < len; i++) {
					double t = (double) i / SAMPLE_RATE;
					float wave = 0.45f + 0.55f * (float) Math.pow(0.5 + 0.5 * Math.sin(2.0 * Math.PI * t / 5.0), 1.6);
					out[i] = noise[i] * wave;
				}
			}
			case 8 -> { // End void phase shimmer
				onePoleLowpass(noise, 320.0f);
				for (int i = 0; i < len; i++) {
					double t = (double) i / SAMPLE_RATE;
					float chime = (float) (Math.sin(2.0 * Math.PI * 311.13 * t) * 0.14
							+ Math.sin(2.0 * Math.PI * 466.16 * t) * 0.10)
							* (0.5f + 0.5f * (float) Math.sin(2.0 * Math.PI * t / 2.5));
					out[i] = noise[i] * 0.5f + chime;
				}
			}
			default -> {
				onePoleLowpass(noise, 480.0f);
				System.arraycopy(noise, 0, out, 0, len);
			}
		}
		crossfadeLoop(out, SAMPLE_RATE / 2);
		normalize(out, 0.52f);
		return toPcm16(out);
	}

	public static ByteBuffer synthFootstep(SurfaceMaterial mat) {
		int len = (int) (SAMPLE_RATE * 0.18f);
		float[] out = new float[len];
		Random rng = new Random(mat.ordinal() * 31337L + 17L);

		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			float noise = rng.nextFloat() * 2.0f - 1.0f;
			double t = (double) i / SAMPLE_RATE;
			float s = switch (mat) {
				case STONE -> {
					float env = (float) Math.exp(-u * 18.0);
					yield (float) (Math.sin(2.0 * Math.PI * 240.0 * t) * 0.45 + noise * 0.55) * env;
				}
				case WOOD -> {
					float env = (float) Math.exp(-u * 12.0);
					yield (float) (Math.sin(2.0 * Math.PI * 165.0 * t) * 0.60
							+ Math.sin(2.0 * Math.PI * 338.0 * t) * 0.25
							+ noise * 0.25) * env;
				}
				case GRASS -> {
					float env = (float) (Math.sin(Math.PI * Math.min(1.0f, u * 1.4f)) * Math.exp(-u * 7.0));
					yield noise * env * 0.75f;
				}
				case SAND -> {
					float env = (float) Math.exp(-u * 9.5);
					yield noise * env * (0.65f + 0.35f * (float) Math.sin(u * 40.0));
				}
				case SNOW -> {
					float env = (float) Math.exp(-u * 10.0);
					float squeak = (float) Math.sin(2.0 * Math.PI * (1450.0 + u * 350.0) * t) * 0.22f;
					yield (noise * 0.65f + squeak) * env;
				}
				case METAL -> {
					float env = (float) Math.exp(-u * 9.0);
					yield (float) (Math.sin(2.0 * Math.PI * 680.0 * t) * 0.45
							+ Math.sin(2.0 * Math.PI * 1190.0 * t) * 0.35
							+ Math.sin(2.0 * Math.PI * 1840.0 * t) * 0.20
							+ noise * 0.15) * env;
				}
				case GLASS -> {
					float env = (float) Math.exp(-u * 11.0);
					yield (float) (Math.sin(2.0 * Math.PI * 1620.0 * t) * 0.50
							+ Math.sin(2.0 * Math.PI * 2440.0 * t) * 0.30
							+ noise * 0.15) * env;
				}
				case ICE -> {
					float env = (float) Math.exp(-u * 13.0);
					yield (float) (Math.sin(2.0 * Math.PI * 1320.0 * t) * 0.35 + noise * 0.65) * env;
				}
				case MUD -> {
					float env = (float) Math.exp(-u * 8.5);
					double f = 140.0 + 180.0 * Math.sin(Math.PI * u);
					yield (float) (Math.sin(2.0 * Math.PI * f * t) * 0.55 + noise * 0.45) * env;
				}
				case SCULK -> {
					float env = (float) Math.exp(-u * 7.5);
					yield (float) (Math.sin(2.0 * Math.PI * 110.0 * t) * 0.55
							+ Math.sin(2.0 * Math.PI * 222.0 * t) * 0.25 + noise * 0.20) * env;
				}
				case NETHER -> {
					float env = (float) Math.exp(-u * 14.0);
					yield (float) (Math.sin(2.0 * Math.PI * 190.0 * t) * 0.45 + noise * 0.60) * env;
				}
				case WOOL -> {
					float env = (float) Math.exp(-u * 15.0);
					yield (float) (Math.sin(2.0 * Math.PI * 95.0 * t) * 0.35 + noise * 0.30) * env;
				}
			};
			out[i] = s;
		}
		if (mat == SurfaceMaterial.GRASS || mat == SurfaceMaterial.SAND) {
			biquadBandpass(out, mat == SurfaceMaterial.GRASS ? 1400.0f : 2100.0f, 1.2f);
		} else if (mat == SurfaceMaterial.WOOL || mat == SurfaceMaterial.MUD) {
			onePoleLowpass(out, 420.0f);
		}
		normalize(out, 0.70f);
		return toPcm16(out);
	}

	public static ByteBuffer synthSonarPing() {
		int len = (int) (SAMPLE_RATE * 0.24f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) (Math.min(1.0f, u * 30.0f) * Math.exp(-u * 9.5));
			double freq = 1760.0 - u * 420.0;
			out[i] = (float) (Math.sin(2.0 * Math.PI * freq * t) * 0.7
					+ Math.sin(2.0 * Math.PI * freq * 2.0 * t) * 0.2) * env;
		}
		normalize(out, 0.78f);
		return toPcm16(out);
	}

	public static ByteBuffer synthEchoReturn(int materialType) {
		// 0 = solid rock thud, 1 = hollow cavern ring, 2 = ore chime, 3 = fluid shimmer
		int len = (int) (SAMPLE_RATE * 0.35f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) Math.exp(-u * (materialType == 2 ? 5.5 : 8.5));
			double val = switch (materialType) {
				case 1 -> Math.sin(2.0 * Math.PI * 523.25 * t) * 0.55 + Math.sin(2.0 * Math.PI * 783.99 * t) * 0.30;
				case 2 -> Math.sin(2.0 * Math.PI * 1318.5 * t) * 0.50 + Math.sin(2.0 * Math.PI * 1975.5 * t) * 0.35;
				case 3 -> Math.sin(2.0 * Math.PI * (640.0 + 180.0 * Math.sin(u * 14.0)) * t) * 0.60;
				default -> Math.sin(2.0 * Math.PI * 220.0 * t) * 0.65 + Math.sin(2.0 * Math.PI * 330.0 * t) * 0.20;
			};
			out[i] = (float) val * env;
		}
		normalize(out, 0.72f);
		return toPcm16(out);
	}

	public static ByteBuffer synthHeartbeat() {
		int len = (int) (SAMPLE_RATE * 0.45f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float lub = (float) (Math.exp(-Math.pow((t - 0.07) / 0.032, 2.0)) * Math.sin(2.0 * Math.PI * 56.0 * t));
			float dub = (float) (Math.exp(-Math.pow((t - 0.21) / 0.026, 2.0)) * Math.sin(2.0 * Math.PI * 48.0 * t) * 0.78);
			out[i] = lub + dub;
		}
		normalize(out, 0.85f);
		return toPcm16(out);
	}

	public static ByteBuffer synthCaveDrip() {
		int len = (int) (SAMPLE_RATE * 0.14f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) Math.exp(-u * 14.0);
			double freq = 720.0 + u * 680.0;
			out[i] = (float) Math.sin(2.0 * Math.PI * freq * t) * env;
		}
		normalize(out, 0.70f);
		return toPcm16(out);
	}

	public static ByteBuffer synthCricketChirp() {
		int len = (int) (SAMPLE_RATE * 0.30f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			float pulse = (float) Math.max(0.0, Math.sin(2.0 * Math.PI * 22.0 * t));
			float env = (float) Math.sin(Math.PI * i / len);
			out[i] = (float) Math.sin(2.0 * Math.PI * 4150.0 * t) * pulse * env;
		}
		normalize(out, 0.42f);
		return toPcm16(out);
	}

	public static ByteBuffer synthDawnBird() {
		int len = (int) (SAMPLE_RATE * 0.42f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			double freq = u < 0.45f ? (1567.0 + u * 520.0) : (2093.0 - (u - 0.45f) * 440.0);
			float env = (float) (Math.sin(Math.PI * u) * (0.75 + 0.25 * Math.sin(u * 26.0)));
			out[i] = (float) Math.sin(2.0 * Math.PI * freq * t) * env;
		}
		normalize(out, 0.48f);
		return toPcm16(out);
	}

	public static ByteBuffer synthIceCreak() {
		int len = (int) (SAMPLE_RATE * 0.55f);
		float[] out = new float[len];
		Random rng = new Random(8801L);
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) (Math.sin(Math.PI * u) * Math.exp(-u * 2.4));
			double freq = 260.0 + 180.0 * Math.sin(u * 9.0) + 90.0 * Math.sin(u * 31.0);
			float crack = (u > 0.42f && u < 0.48f) ? (rng.nextFloat() * 2.0f - 1.0f) * 0.7f : 0.0f;
			out[i] = (float) (Math.sin(2.0 * Math.PI * freq * t) * 0.5 + crack) * env;
		}
		normalize(out, 0.65f);
		return toPcm16(out);
	}

	public static ByteBuffer synthThunderTail() {
		int len = (int) (SAMPLE_RATE * 2.6f);
		float[] noise = pinkNoise(len, 9915L);
		onePoleLowpass(noise, 130.0f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			float env = (float) (Math.min(1.0f, u * 12.0f) * Math.exp(-u * 2.6));
			float roll = 0.75f + 0.25f * (float) Math.sin(u * 18.0);
			out[i] = noise[i] * env * roll;
		}
		normalize(out, 0.85f);
		return toPcm16(out);
	}

	public static ByteBuffer synthLandingThud() {
		int len = (int) (SAMPLE_RATE * 0.26f);
		float[] out = new float[len];
		Random rng = new Random(5512L);
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) Math.exp(-u * 13.0);
			double f = 115.0 - u * 65.0;
			out[i] = (float) (Math.sin(2.0 * Math.PI * f * t) * 0.75 + (rng.nextFloat() * 2.0f - 1.0f) * 0.25) * env;
		}
		onePoleLowpass(out, 360.0f);
		normalize(out, 0.82f);
		return toPcm16(out);
	}

	public static ByteBuffer synthTinnitusRing() {
		int len = SAMPLE_RATE * 2;
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			double t = (double) i / SAMPLE_RATE;
			out[i] = (float) (Math.sin(2.0 * Math.PI * 3680.0 * t) * 0.65
					+ Math.sin(2.0 * Math.PI * 3692.0 * t) * 0.35);
		}
		crossfadeLoop(out, SAMPLE_RATE / 4);
		normalize(out, 0.24f);
		return toPcm16(out);
	}

	public static ByteBuffer synthThreatTick() {
		int len = (int) (SAMPLE_RATE * 0.16f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) Math.exp(-u * 16.0);
			out[i] = (float) (Math.sin(2.0 * Math.PI * 92.0 * t) * 0.7
					+ Math.sin(2.0 * Math.PI * 138.0 * t) * 0.3) * env;
		}
		normalize(out, 0.75f);
		return toPcm16(out);
	}

	public static ByteBuffer synthArmorClink() {
		int len = (int) (SAMPLE_RATE * 0.11f);
		float[] out = new float[len];
		for (int i = 0; i < len; i++) {
			float u = (float) i / len;
			double t = (double) i / SAMPLE_RATE;
			float env = (float) Math.exp(-u * 18.0);
			out[i] = (float) (Math.sin(2.0 * Math.PI * 1120.0 * t) * 0.5
					+ Math.sin(2.0 * Math.PI * 1980.0 * t) * 0.35
					+ Math.sin(2.0 * Math.PI * 2890.0 * t) * 0.15) * env;
		}
		normalize(out, 0.52f);
		return toPcm16(out);
	}
}
