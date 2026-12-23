package com.may.phototidy;

import java.util.*;

/** Image features are computed from equal-sized, orientation-correct thumbnails. */
public final class Similarity {
  public static final int SIDE = 32;
  private static final double[][] COS = new double[8][SIDE];

  static {
    for (int k = 0; k < 8; k++)
      for (int x = 0; x < SIDE; x++) COS[k][x] = Math.cos((2 * x + 1) * k * Math.PI / (2 * SIDE));
  }

  public static final class Feature {
    public long hash;
    public float sharpness, exposure, deviation;
    public float red, green, blue;
    public byte[] gray;
  }

  public static Feature extract(int[] pixels, double sharpness) {
    if (pixels.length != SIDE * SIDE) throw new IllegalArgumentException("Expected 32×32 pixels");
    Feature f = new Feature();
    double[] gray = new double[pixels.length];
    double sum = 0, squared = 0;
    for (int i = 0; i < pixels.length; i++) {
      int r = (pixels[i] >> 16) & 255, g = (pixels[i] >> 8) & 255, b = pixels[i] & 255;
      gray[i] = .299 * r + .587 * g + .114 * b;
      sum += gray[i];
      squared += gray[i] * gray[i];
      f.red += r;
      f.green += g;
      f.blue += b;
    }
    f.red /= pixels.length;
    f.green /= pixels.length;
    f.blue /= pixels.length;
    f.exposure = (float) (sum / pixels.length);
    f.deviation = (float) Math.sqrt(Math.max(0, squared / pixels.length - f.exposure * f.exposure));
    f.sharpness = (float) sharpness;
    f.gray = new byte[256];
    for (int y = 0; y < 16; y++)
      for (int x = 0; x < 16; x++) {
        int p = y * 2 * SIDE + x * 2;
        f.gray[y * 16 + x] =
            (byte) Math.round((gray[p] + gray[p + 1] + gray[p + SIDE] + gray[p + SIDE + 1]) / 4);
      }
    double[][] horizontal = new double[SIDE][8];
    for (int y = 0; y < SIDE; y++)
      for (int u = 0; u < 8; u++)
        for (int x = 0; x < SIDE; x++) horizontal[y][u] += gray[y * SIDE + x] * COS[u][x];
    double[] dct = new double[64];
    for (int v = 0; v < 8; v++)
      for (int u = 0; u < 8; u++)
        for (int y = 0; y < SIDE; y++) dct[v * 8 + u] += horizontal[y][u] * COS[v][y];
    double[] sorted = Arrays.copyOfRange(dct, 1, 64);
    Arrays.sort(sorted);
    double median = sorted[31];
    for (int i = 1; i < 64; i++) if (dct[i] > median) f.hash |= 1L << i;
    return f;
  }

  public static double sharpness(int[] pixels, int width, int height) {
    double sum = 0, squared = 0;
    int count = 0;
    for (int y = 1; y < height - 1; y++)
      for (int x = 1; x < width - 1; x++) {
        int p = y * width + x;
        double lap =
            4 * luma(pixels[p])
                - luma(pixels[p - 1])
                - luma(pixels[p + 1])
                - luma(pixels[p - width])
                - luma(pixels[p + width]);
        sum += lap;
        squared += lap * lap;
        count++;
      }
    return count == 0 ? 0 : Math.max(0, squared / count - Math.pow(sum / count, 2));
  }

  private static double luma(int p) {
    return .299 * ((p >> 16) & 255) + .587 * ((p >> 8) & 255) + .114 * (p & 255);
  }

  // Flat images carry too little evidence to compare by their hash.
  static boolean isInformative(Feature feature) {
    return feature.deviation >= 9;
  }

  public static boolean matches(Feature a, Feature b, double aspectA, double aspectB, int level) {
    double aspectLimit = level == 0 ? .035 : level == 1 ? .08 : .15;
    if (Math.abs(Math.log(aspectA / aspectB)) > aspectLimit) return false;
    if (!isInformative(a) || !isInformative(b)) return false;
    int radius = level == 0 ? 6 : level == 1 ? 10 : 14;
    if (Long.bitCount(a.hash ^ b.hash) > radius) return false;
    double colorDistance =
        Math.abs((a.red - a.green) - (b.red - b.green))
            + Math.abs((a.blue - a.green) - (b.blue - b.green));
    if (colorDistance > (level == 0 ? 24 : level == 1 ? 40 : 60)) return false;
    double aa = 0, bb = 0, ab = 0, meanA = 0, meanB = 0;
    for (int i = 0; i < 256; i++) {
      meanA += a.gray[i] & 255;
      meanB += b.gray[i] & 255;
    }
    meanA /= 256;
    meanB /= 256;
    for (int i = 0; i < 256; i++) {
      double x = (a.gray[i] & 255) - meanA, y = (b.gray[i] & 255) - meanB;
      aa += x * x;
      bb += y * y;
      ab += x * y;
    }
    double correlation = ab / Math.sqrt(Math.max(1, aa * bb));
    return correlation >= (level == 0 ? .975 : level == 1 ? .94 : .88);
  }

  public static final long NEARBY_WINDOW_MS = 5 * 60 * 1000L;

  /** Looser scene match for photos taken within a short time window. */
  public static boolean matchesNearby(
      Feature a, Feature b, double aspectA, double aspectB, long dateA, long dateB) {
    if (dateA <= 0 || dateB <= 0 || Math.abs(dateA - dateB) > NEARBY_WINDOW_MS) return false;
    if (Math.abs(Math.log(aspectA / aspectB)) > .15) return false;
    if (!isInformative(a) || !isInformative(b)) return false;
    if (Long.bitCount(a.hash ^ b.hash) > 22) return false;
    double colorDistance =
        Math.abs((a.red - a.green) - (b.red - b.green))
            + Math.abs((a.blue - a.green) - (b.blue - b.green));
    if (colorDistance > 42) return false;
    double aa = 0, bb = 0, ab = 0, meanA = 0, meanB = 0;
    for (int i = 0; i < 256; i++) {
      meanA += a.gray[i] & 255;
      meanB += b.gray[i] & 255;
    }
    meanA /= 256;
    meanB /= 256;
    for (int i = 0; i < 256; i++) {
      double x = (a.gray[i] & 255) - meanA, y = (b.gray[i] & 255) - meanB;
      aa += x * x;
      bb += y * y;
      ab += x * y;
    }
    double correlation = ab / Math.sqrt(Math.max(1, aa * bb));
    return correlation >= .62;
  }

  /** Better sharpness, usable exposure, and resolution raise the recommendation score. */
  public static double quality(Feature f, long pixelCount) {
    return Math.log1p(f.sharpness) * .78
        + Math.log1p(pixelCount / 1_000_000.0) * .22
        - Math.max(0, Math.abs(f.exposure - 128) - 80) * .025;
  }

  /** Metric index avoids a full pairwise comparison of a large library. */
  public static final class Index {
    private Node root;

    private static final class Node {
      final long hash;
      final List<Integer> ids = new ArrayList<>();
      final Map<Integer, Node> children = new HashMap<>();

      Node(long h, int id) {
        hash = h;
        ids.add(id);
      }
    }

    public void add(long hash, int id) {
      if (root == null) {
        root = new Node(hash, id);
        return;
      }
      Node n = root;
      while (true) {
        int d = Long.bitCount(n.hash ^ hash);
        if (d == 0) {
          n.ids.add(id);
          return;
        }
        Node next = n.children.get(d);
        if (next == null) {
          n.children.put(d, new Node(hash, id));
          return;
        }
        n = next;
      }
    }

    public List<Integer> find(long hash, int radius) {
      List<Integer> found = new ArrayList<>();
      if (root == null) return found;
      ArrayDeque<Node> queue = new ArrayDeque<>();
      queue.add(root);
      while (!queue.isEmpty()) {
        Node n = queue.removeLast();
        int d = Long.bitCount(n.hash ^ hash);
        if (d <= radius) found.addAll(n.ids);
        for (Map.Entry<Integer, Node> e : n.children.entrySet())
          if (e.getKey() >= d - radius && e.getKey() <= d + radius) queue.add(e.getValue());
      }
      return found;
    }
  }
}
