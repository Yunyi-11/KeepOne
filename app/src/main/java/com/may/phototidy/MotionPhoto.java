package com.may.phototidy;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;

/** Locates a validated MP4 inside a motion-photo container, including legacy vendor trailers. */
final class MotionPhoto {
  static final class Clip {
    final long offset, length;

    Clip(long offset, long length) {
      this.offset = offset;
      this.length = length;
    }
  }

  static boolean canContainClip(String mime) {
    return mime == null
        || (mime.equals("image/jpeg") || mime.equals("image/jpg"))
        || mime.equals("image/heic")
        || mime.equals("image/heif")
        || mime.equals("image/avif");
  }

  static Clip find(File source) throws IOException {
    try (RandomAccessFile file = new RandomAccessFile(source, "r")) {
      return find(file.getChannel());
    }
  }

  static Clip find(FileChannel file) throws IOException {
    ByteBuffer block = ByteBuffer.allocate(65536);
    byte[] bytes = block.array();
    long position = 0, end = file.size();
    while (position < end) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
      block.clear();
      int read = file.read(block, position);
      if (read < 8) break;
      for (int i = 4; i + 4 <= read; i++) {
        if (bytes[i] == 'f' && bytes[i + 1] == 't' && bytes[i + 2] == 'y' && bytes[i + 3] == 'p') {
          long candidate = position + i - 4;
          // A standalone video is not a photo with an embedded clip.
          if (candidate > 0) {
            Clip clip = validate(file, candidate, end);
            if (clip != null) return clip;
          }
        }
      }
      position += read - 7; // Preserve signatures that straddle a block boundary.
    }
    return null;
  }

  private static Clip validate(FileChannel file, long start, long end) throws IOException {
    long position = start;
    ByteBuffer box = ByteBuffer.allocate(16);
    boolean movie = false, media = false;
    int boxes = 0;
    while (position + 8 <= end && boxes < 10000) {
      readBox(file, box, position, 8);
      long length = Integer.toUnsignedLong(box.getInt());
      byte[] typeBytes = new byte[4];
      box.get(typeBytes);
      String type = new String(typeBytes, StandardCharsets.US_ASCII);
      boolean printableType = true;
      for (byte value : typeBytes) printableType &= value >= 32 && value <= 126;
      if (!printableType) break;
      int header = 8;
      if (length == 1) {
        if (end - position < 16) return null;
        readBox(file, box, position + 8, 8);
        length = box.getLong();
        header = 16;
      }
      if (length == 0) length = end - position;
      if (length < header || length > end - position) break;
      if (boxes == 0) {
        if (!type.equals("ftyp") || length < 16 || length > 4096) return null;
        // Vendor-specific brands are valid. Require both movie metadata and media payload below.
      } else if (type.equals("ftyp")) break;
      movie |= type.equals("moov");
      media |= type.equals("mdat");
      position += length;
      boxes++;
    }
    return movie && media ? new Clip(start, position - start) : null;
  }

  private static void readBox(FileChannel file, ByteBuffer buffer, long position, int length)
      throws IOException {
    buffer.clear();
    buffer.limit(length);
    while (buffer.hasRemaining()) {
      int read = file.read(buffer, position);
      if (read <= 0) throw new EOFException();
      position += read;
    }
    buffer.flip();
  }

  static void extract(File source, Clip clip, File destination) throws IOException {
    try (RandomAccessFile input = new RandomAccessFile(source, "r")) {
      extract(input.getChannel(), clip, destination);
    }
  }

  static void extract(FileChannel input, Clip clip, File destination) throws IOException {
    if (clip.offset < 0 || clip.length <= 0 || clip.offset > input.size() - clip.length)
      throw new IOException("Invalid motion-photo bounds");
    try (OutputStream output = new FileOutputStream(destination)) {
      ByteBuffer buffer = ByteBuffer.allocate(65536);
      long position = clip.offset, remaining = clip.length;
      while (remaining > 0) {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        buffer.clear();
        buffer.limit((int) Math.min(buffer.capacity(), remaining));
        int read = input.read(buffer, position);
        if (read <= 0) throw new EOFException();
        output.write(buffer.array(), 0, read);
        position += read;
        remaining -= read;
      }
    }
  }
}
