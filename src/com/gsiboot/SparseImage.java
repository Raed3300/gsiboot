package com.gsiboot;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Expands an Android sparse image (simg) into a raw image, streaming. */
final class SparseImage {
    static final int MAGIC = 0xED26FF3A;
    private static final int RAW = 0xCAC1, FILL = 0xCAC2, DONT_CARE = 0xCAC3, CRC32 = 0xCAC4;

    interface Progress { void bytes(long done, long total); }

    private SparseImage() {}

    private static int le32(DataInputStream in) throws IOException {
        int a = in.readUnsignedByte(), b = in.readUnsignedByte(), c = in.readUnsignedByte(), d = in.readUnsignedByte();
        return a | b << 8 | c << 16 | d << 24;
    }

    private static int le16(DataInputStream in) throws IOException {
        int a = in.readUnsignedByte(), b = in.readUnsignedByte();
        return a | b << 8;
    }

    /** The stream must be positioned at the start of the sparse header. */
    static void expand(InputStream raw, OutputStream out, Progress progress) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        if (le32(in) != MAGIC) throw new IOException("not a sparse image");
        le16(in); le16(in);                       // major, minor
        int fileHdr = le16(in), chunkHdr = le16(in);
        long blk = le32(in) & 0xFFFFFFFFL;
        long totalBlks = le32(in) & 0xFFFFFFFFL;
        long chunks = le32(in) & 0xFFFFFFFFL;
        le32(in);                                 // image checksum
        in.skipBytes(fileHdr - 28);

        long total = blk * totalBlks, done = 0;
        byte[] buf = new byte[1 << 20];
        for (long i = 0; i < chunks; i++) {
            int type = le16(in);
            le16(in);
            long sz = (le32(in) & 0xFFFFFFFFL) * blk;
            le32(in);                             // total_sz incl. header
            in.skipBytes(chunkHdr - 12);
            switch (type) {
                case RAW: {
                    long left = sz;
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) throw new EOFException("truncated raw chunk");
                        out.write(buf, 0, n);
                        left -= n;
                    }
                    break;
                }
                case FILL: {
                    byte[] pat = new byte[4];
                    in.readFully(pat);
                    for (int j = 0; j < buf.length; j++) buf[j] = pat[j & 3];
                    long left = sz;
                    while (left > 0) {
                        int n = (int) Math.min(buf.length, left);
                        out.write(buf, 0, n);
                        left -= n;
                    }
                    break;
                }
                case DONT_CARE: {
                    java.util.Arrays.fill(buf, (byte) 0);
                    long left = sz;
                    while (left > 0) {
                        int n = (int) Math.min(buf.length, left);
                        out.write(buf, 0, n);
                        left -= n;
                    }
                    break;
                }
                case CRC32:
                    in.skipBytes(4);
                    break;
                default:
                    throw new IOException("unknown sparse chunk 0x" + Integer.toHexString(type));
            }
            done += sz;
            if (progress != null) progress.bytes(done, total);
        }
    }
}
