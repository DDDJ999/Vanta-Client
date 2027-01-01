package dev.vanta;

import java.io.*;
import java.nio.file.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.*;

/**
 * Reads blueprint files from strangers. The game's own reader believes whatever length a file claims and sets that much memory aside,
 * so a file of a few bytes can bring the game down. This walks through the whole file first and only then lets the game read it.
 */
final class Nbt {
    /** Unpacked size, number of values and depth no real blueprint comes near */
    private static final long BYTES = 192L << 20; private static final int VALUES = 8_000_000, DEPTH = 64;

    static CompoundTag read(Path f) throws IOException {
        try (InputStream in = open(f)) { new Nbt(new DataInputStream(in)).whole(); }
        try (InputStream in = open(f)) { return NbtIo.read(new DataInputStream(in), NbtAccounter.create(3L << 30)); }
    }
    /** Most programs zip these files, some websites hand them out unzipped or packed in another way. The first bytes tell. */
    private static InputStream open(Path f) throws IOException {
        InputStream raw = new BufferedInputStream(Files.newInputStream(f), 1 << 16);
        try {
            raw.mark(4); int a = raw.read(), b = raw.read(); raw.reset();
            if (a == 0x1F && b == 0x8B) return new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16);
            if (a == 0x78 && (b == 0x01 || b == 0x5E || b == 0x9C || b == 0xDA)) return new BufferedInputStream(new java.util.zip.InflaterInputStream(raw), 1 << 16);
            if (a == 10) return raw;
            if (a == 'P' && b == 'K') { var z = new java.util.zip.ZipInputStream(raw); for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) if (!e.isDirectory() && e.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(litematic|schem|nbt)")) return packed(z); throw new IOException("it's a zip file without a blueprint in it"); }
            throw new IOException(a == '<' ? "it's a web page, not the blueprint itself. Download it again with the site's download button" : a < 0 ? "the file is empty" : "it isn't a blueprint");
        } catch (IOException | RuntimeException e) { raw.close(); throw e; }
    }
    /** A blueprint inside a zip file can be zipped once more itself. */
    private static InputStream packed(InputStream z) throws IOException { InputStream i = new BufferedInputStream(z, 1 << 16); i.mark(4); int a = i.read(), b = i.read(); i.reset(); return a == 0x1F && b == 0x8B ? new BufferedInputStream(new GZIPInputStream(i, 1 << 16), 1 << 16) : i; }

    private final DataInputStream in; private long bytes; private int values; private final byte[] bin = new byte[1 << 15];
    private Nbt(DataInputStream in) { this.in = in; }
    private void whole() throws IOException {
        try { int t = in.readUnsignedByte(); if (t != 10) throw new IOException("it isn't a blueprint"); skip(in.readUnsignedShort()); value(10, 0); }
        catch (EOFException e) { throw new IOException("the file is cut off or damaged"); }
    }
    private void skip(long n) throws IOException {
        if (n < 0) throw new IOException("the file is damaged"); if ((bytes += n) > BYTES) throw new IOException("the file is too big when it's unpacked");
        while (n > 0) { int k = in.read(bin, 0, (int) Math.min(n, bin.length)); if (k < 0) throw new EOFException(); n -= k; }
    }
    private void value(int type, int depth) throws IOException {
        if (depth > DEPTH) throw new IOException("the file is damaged"); if ((values += type == 10 ? 12 : type == 9 ? 4 : 1) > 3 * VALUES) throw new IOException("there's too much in it");
        switch (type) {
            case 1 -> skip(1); case 2 -> skip(2); case 3, 5 -> skip(4); case 4, 6 -> skip(8);
            case 7 -> skip(in.readInt()); case 8 -> skip(in.readUnsignedShort()); case 11 -> skip(4L * in.readInt()); case 12 -> skip(8L * in.readInt());
            case 9 -> { int t = in.readUnsignedByte(), n = in.readInt(); if (n < 0 || t == 0 && n > 0 || t > 12) throw new IOException("the file is damaged"); if (n > VALUES) throw new IOException("there's too much in it"); for (int i = 0; i < n; i++) value(t, depth + 1); }
            case 10 -> { for (int t; (t = in.readUnsignedByte()) != 0; ) { if (t > 12) throw new IOException("the file is damaged"); skip(in.readUnsignedShort()); value(t, depth + 1); } }
            default -> throw new IOException("the file is damaged");
        }
    }
}
