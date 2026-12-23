package com.may.phototidy;

import java.util.*;

public final class SimilarityTest {
  static void check(boolean result, String label) {
    if (!result) throw new AssertionError(label);
    System.out.println("PASS " + label);
  }

  static int[] scene(int seed) {
    int[] p = new int[1024];
    Random random = new Random(seed);
    int[][] centers = new int[14][5];
    for (int[] c : centers) {
      c[0] = random.nextInt(32);
      c[1] = random.nextInt(32);
      c[2] = random.nextInt(255);
      c[3] = random.nextInt(255);
      c[4] = random.nextInt(255);
    }
    for (int y = 0; y < 32; y++)
      for (int x = 0; x < 32; x++) {
        double r = 0, g = 0, b = 0, w = 0;
        for (int[] c : centers) {
          double v = Math.exp(-((x - c[0]) * (x - c[0]) + (y - c[1]) * (y - c[1])) / 25.0);
          r += v * c[2];
          g += v * c[3];
          b += v * c[4];
          w += v;
        }
        p[y * 32 + x] = 0xff000000 | ((int) (r / w) << 16) | ((int) (g / w) << 8) | (int) (b / w);
      }
    return p;
  }

  static Similarity.Feature feature(int[] p) {
    return Similarity.extract(p, Similarity.sharpness(p, 32, 32));
  }

  public static void main(String[] args) {
    int[] original = scene(1), bright = original.clone(), blur = original.clone();
    for (int i = 0; i < bright.length; i++) {
      int p = original[i];
      bright[i] =
          0xff000000
              | (Math.min(255, ((p >> 16) & 255) + 10) << 16)
              | (Math.min(255, ((p >> 8) & 255) + 10) << 8)
              | Math.min(255, (p & 255) + 10);
    }
    for (int y = 1; y < 31; y++)
      for (int x = 1; x < 31; x++) {
        int r = 0, g = 0, b = 0;
        for (int dy = -1; dy <= 1; dy++)
          for (int dx = -1; dx <= 1; dx++) {
            int p = original[(y + dy) * 32 + x + dx];
            r += (p >> 16) & 255;
            g += (p >> 8) & 255;
            b += p & 255;
          }
        blur[y * 32 + x] = 0xff000000 | ((r / 9) << 16) | ((g / 9) << 8) | (b / 9);
      }
    Similarity.Feature a = feature(original), b = feature(bright), c = feature(blur);
    check(Similarity.matches(a, feature(original), 1, 1, 0), "identical structured image groups");
    check(Similarity.matches(a, b, 1, 1, 1), "exposure change groups");
    check(Similarity.matches(a, c, 1, 1, 1), "slight blur groups");
    Similarity.Feature middle = feature(bright), broad = feature(bright);
    middle.hash = a.hash ^ 0xffL;
    broad.hash = a.hash ^ 0xfffL;
    check(!Similarity.matches(a, middle, 1, 1, 0) && Similarity.matches(a, middle, 1, 1, 1),
        "standard admits a candidate outside the strict hash radius");
    check(!Similarity.matches(a, broad, 1, 1, 1) && Similarity.matches(a, broad, 1, 1, 2),
        "loose admits a candidate outside the standard hash radius");
    check(!Similarity.matches(a, a, 1, 1.5, 1), "different composition aspect stays separate");
    int falseMatches = 0;
    for (int i = 2; i < 102; i++)
      if (Similarity.matches(a, feature(scene(i)), 1, 1, 1)) falseMatches++;
    check(falseMatches == 0, "100 unrelated scenes stay separate");
    int[] flat = new int[1024];
    Arrays.fill(flat, 0xffcccccc);
    check(
        !Similarity.matches(feature(flat), feature(flat), 1, 1, 1),
        "flat image hash is insufficient evidence");
    int[] edges = new int[192 * 192], soft = new int[edges.length];
    for (int y = 0; y < 192; y++)
      for (int x = 0; x < 192; x++) {
        int v = x < 96 ? 40 : 210;
        edges[y * 192 + x] = 0xff000000 | v * 0x010101;
        int s = (int) (40 + 170 / (1 + Math.exp(-(x - 96) / 5.0)));
        soft[y * 192 + x] = 0xff000000 | s * 0x010101;
      }
    check(
        Similarity.sharpness(edges, 192, 192) > Similarity.sharpness(soft, 192, 192),
        "clear edge outranks blurred edge");
    Similarity.Index index = new Similarity.Index();
    Random random = new Random(12);
    long[] hashes = new long[18000];
    for (int i = 0; i < hashes.length; i++) {
      hashes[i] = random.nextLong();
      index.add(hashes[i], i);
    }
    long start = System.nanoTime();
    for (int q = 0; q < 50; q++) {
      Set<Integer> found = new HashSet<>(index.find(hashes[q], 10));
      Set<Integer> expected = new HashSet<>();
      for (int j = 0; j < hashes.length; j++)
        if (Long.bitCount(hashes[q] ^ hashes[j]) <= 10) expected.add(j);
      if (!found.equals(expected)) throw new AssertionError("index completeness");
    }
    check(true, "18,000-photo index agrees with exhaustive search");
    index.add(hashes[0], 18000);
    check(index.find(hashes[0], 0).contains(18000), "identical hash retains both photo IDs");
    System.out.println(
        "50 indexed queries and exhaustive verification: "
            + (System.nanoTime() - start) / 1_000_000
            + " ms");
  }
}
