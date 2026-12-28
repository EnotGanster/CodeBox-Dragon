package com.example.codeboxtest;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Stage 21.4: single-process startup guard; no Android or project dependencies. */
public final class DragonSafeMode {
    private static final int MAGIC = 0x44534D31; // DSM1
    private static final int LIMIT = 2;
    private static final String FILE = "dragon_startup_state_v1.bin";
    private static final int STATE_BYTES = 26;

    private DragonSafeMode() { }

    /** Call exactly once per main process, before optional initialization. */
    public static synchronized Launch begin(File privateFilesDir) throws IOException {
        if (privateFilesDir == null || !privateFilesDir.isDirectory())
            throw new IOException("Recovery: private files directory unavailable");
        File file = new File(privateFilesDir.getCanonicalFile(), FILE);
        State old;
        boolean damaged = false;
        try {
            old = read(file);
        } catch (InvalidStateException e) {
            // Corrupt metadata is not proof of a crash. Use conservative recovery.
            old = new State(new UUID(0, 0), 0, false, true);
            damaged = true;
        }
        int count = old.pending ? Math.min(LIMIT, old.count + 1) : old.count;
        boolean safe = old.safe || count >= LIMIT;
        UUID id = UUID.randomUUID();
        write(file, new State(id, count, true, safe));
        return new Launch(file, id, safe, count, damaged);
    }

    public static final class Launch {
        private final File file;
        private final UUID id;
        private final boolean safe;
        private final int interrupted;
        private final boolean damaged;

        private Launch(File file, UUID id, boolean safe, int interrupted, boolean damaged) {
            this.file = file;
            this.id = id;
            this.safe = safe;
            this.interrupted = interrupted;
            this.damaged = damaged;
        }

        public boolean isSafeMode() { return safe; }
        public int getInterruptedStarts() { return interrupted; }
        public boolean wasStateDamaged() { return damaged; }

        /** Only after the intended screen is usable and critical startup has completed.
         *  A successful safe-mode launch does not turn off safe mode. */
        public void markHealthy() throws IOException {
            synchronized (DragonSafeMode.class) {
                State now = current();
                if (!now.pending) return;
                write(file, new State(id, 0, false, now.safe));
            }
        }

        /** User explicitly requests a safe launch. Applies only on next process start. */
        public void requestSafeOnNextLaunch() throws IOException {
            synchronized (DragonSafeMode.class) {
                current();
                write(file, new State(id, 0, false, true));
            }
        }

        /** User explicitly requests one normal retry. If interrupted, return to safe mode. */
        public void requestNormalOnNextLaunch() throws IOException {
            synchronized (DragonSafeMode.class) {
                current();
                write(file, new State(id, LIMIT - 1, false, false));
            }
        }

        private State current() throws IOException {
            State now = read(file);
            if (!id.equals(now.id)) throw new IOException("Recovery: stale launch session");
            return now;
        }
    }

    private static final class State {
        final UUID id;
        final int count;
        final boolean pending;
        final boolean safe;
        State(UUID id, int count, boolean pending, boolean safe) {
            this.id = id; this.count = count; this.pending = pending; this.safe = safe;
        }
    }

    private static final class InvalidStateException extends IOException {
        private static final long serialVersionUID=1L;
        InvalidStateException() { super("Recovery: invalid startup state"); }
    }

    private static State read(File file) throws IOException {
        Path path = file.toPath();
        if (Files.isSymbolicLink(path)) throw new IOException("Recovery: invalid state path");
        if (Files.notExists(path)) return new State(new UUID(0, 0), 0, false, false);
        if (!Files.isRegularFile(path)) throw new IOException("Recovery: state is not a file");
        if (Files.size(path) != STATE_BYTES) throw new InvalidStateException();
        try (DataInputStream in = new DataInputStream(Files.newInputStream(path))) {
            if (in.readInt() != MAGIC) throw new InvalidStateException();
            UUID id = new UUID(in.readLong(), in.readLong());
            int count = in.readInt();
            int pending = in.readUnsignedByte();
            int safe = in.readUnsignedByte();
            if (count < 0 || count > LIMIT || pending > 1 || safe > 1 || in.read() != -1)
                throw new InvalidStateException();
            return new State(id, count, pending == 1, safe == 1);
        } catch (java.io.EOFException e) {
            throw new InvalidStateException();
        }
    }

    private static void write(File file, State state) throws IOException {
        Path target = file.toPath();
        Path temp = Files.createTempFile(target.getParent(), "dragon_startup_", ".tmp");
        try {
            try (FileOutputStream stream = new FileOutputStream(temp.toFile());
                 DataOutputStream out = new DataOutputStream(stream)) {
                out.writeInt(MAGIC);
                out.writeLong(state.id.getMostSignificantBits());
                out.writeLong(state.id.getLeastSignificantBits());
                out.writeInt(state.count);
                out.writeByte(state.pending ? 1 : 0);
                out.writeByte(state.safe ? 1 : 0);
                out.flush();
                stream.getFD().sync();
            }
            // No non-atomic fallback: keep old state if storage rejects replacement.
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
