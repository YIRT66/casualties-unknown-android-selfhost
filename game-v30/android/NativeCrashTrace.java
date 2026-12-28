package com.casualtiesport.selfhost;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class NativeCrashTrace {
    private static final int MAX_FRAMES = 16;
    private static final int MAX_TRACE = 16 * 1024 * 1024;
    private static final int MAX_THREAD = 1024 * 1024;
    private static final Pattern MODULE = Pattern.compile(
            "(?:lib(?:il2cpp|unity|_burst_generated|cuplayback|main|c|art|android_runtime|hwui|EGL|"
            + "GLESv2(?:_adreno|_emulation)?|GLES_mali|vulkan|gsl|llvm-glnext)|"
            + "vulkan\\.(?:adreno|mali|powervr|freedreno|virtio|ranchu))\\.so");
    private static final Pattern TEXT_FRAME = Pattern.compile("^\\s*#\\d+\\s+pc\\s+([a-fA-F0-9]{1,16})\\s+(\\S+)");
    private static final Pattern TEXT_SIGNAL = Pattern.compile("^signal \\d+ [^,]+, code (-?\\d{1,5})\\b");

    final String status;
    final List<String> frames;
    final Integer signalCode;

    NativeCrashTrace(String status) {
        this(status, Collections.emptyList(), null);
    }

    private NativeCrashTrace(String status, List<String> frames, Integer signalCode) {
        this.status = status;
        this.frames = frames;
        this.signalCode = signalCode;
    }

    static NativeCrashTrace read(InputStream stream) throws IOException {
        if (stream == null) return new NativeCrashTrace("unavailable");
        BufferedInputStream input = new BufferedInputStream(stream);
        input.mark(2);
        int first = input.read(), second = input.read();
        input.reset();
        // 系统原生报告通常为 protobuf。兼容返回文本 tombstone 的系统实现。
        if ((first == '*' && (second == '*' || second == ' ')) || (first == 'B' && second == 'u') ||
                (first == 'b' && second == 'a') || (first == 's' && second == 'i') || first == '#')
            return fromText(input);
        return fromProto(input);
    }

    private static NativeCrashTrace fromProto(InputStream input) {
        long tid = -1;
        Integer signal = null;
        Map<Long, List<String>> threads = new HashMap<>();
        Map<Long, List<String>> guestThreads = new HashMap<>();
        Proto root = new Proto(input, MAX_TRACE);
        boolean incomplete = false;
        try {
            for (int tag; (tag = root.tag()) != 0;) {
                if (tag == 48) tid = root.number();
                else if (tag == 82) signal = readSignal(root.message(64 * 1024));
                else if (tag == 130 || tag == 202) {
                    int count = threads.size() + guestThreads.size();
                    if (count >= 1024) root.skip(tag);
                    else readThread(root.message(MAX_THREAD), tag == 130 ? threads : guestThreads);
                } else root.skip(tag);
                if (tid > 0 && signal != null && hasGameFrame(threads.get(tid))) break;
            }
        } catch (IOException error) {
            incomplete = true;
        }
        List<String> frames = threads.get(tid);
        List<String> guest = guestThreads.get(tid);
        if (hasGameFrame(guest) && !hasGameFrame(frames)) frames = guest;
        if (frames == null || frames.isEmpty()) frames = guest;
        if (frames != null && !frames.isEmpty()) return new NativeCrashTrace("protobuf", frames, signal);
        return new NativeCrashTrace(incomplete ? "read_error" : "no_frames", Collections.emptyList(), signal);
    }

    private static boolean hasGameFrame(List<String> frames) {
        if (frames == null) return false;
        for (String frame : frames)
            if (frame.startsWith("libil2cpp.so+") || frame.startsWith("libunity.so+") ||
                    frame.startsWith("lib_burst_generated.so+") || frame.startsWith("libcuplayback.so+")) return true;
        return false;
    }

    private static Integer readSignal(Proto proto) throws IOException {
        for (int tag; (tag = proto.tag()) != 0;) {
            if (tag == 24) return (int)proto.number();
            proto.skip(tag);
        }
        return null;
    }

    private static void readThread(Proto entry, Map<Long, List<String>> threads) throws IOException {
        long tid = -1;
        Proto thread = null;
        for (int tag; (tag = entry.tag()) != 0;) {
            if (tag == 8) tid = entry.number();
            else if (tag == 18) thread = entry.message(MAX_THREAD);
            else entry.skip(tag);
        }
        if (tid < 0 || thread == null) return;
        List<String> frames = new ArrayList<>();
        for (int tag; frames.size() < MAX_FRAMES && (tag = thread.tag()) != 0;) {
            if (tag != 34) { thread.skip(tag); continue; }
            Proto frame = thread.message(4096);
            String module = "";
            long offset = 0;
            for (int field; (field = frame.tag()) != 0;) {
                if (field == 8) offset = frame.number();
                else if (field == 50) module = frame.string();
                else frame.skip(field);
            }
            addFrame(frames, module, Long.toUnsignedString(offset, 16));
        }
        if (!frames.isEmpty()) threads.put(tid, frames);
    }

    private static NativeCrashTrace fromText(InputStream input) throws IOException {
        List<String> frames = new ArrayList<>();
        Integer signal = null;
        boolean backtrace = false;
        // 只读取首个 backtrace。文本上限也限制长行，避免恢复时分配过多内存。
        byte[] prefix = new byte[256 * 1024];
        int length = 0;
        for (int n; length < prefix.length && (n = input.read(prefix, length, prefix.length - length)) > 0;)
            length += n;
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(prefix, 0, length), StandardCharsets.UTF_8))) {
            for (String line; frames.size() < MAX_FRAMES && (line = lines.readLine()) != null;) {
                Matcher sig = TEXT_SIGNAL.matcher(line);
                if (sig.find()) signal = Integer.parseInt(sig.group(1));
                if (line.trim().equals("backtrace:")) {
                    if (backtrace) break;
                    backtrace = true;
                    continue;
                }
                Matcher frame = TEXT_FRAME.matcher(line);
                if (frame.find()) {
                    backtrace = true;
                    addFrame(frames, frame.group(2), Long.toUnsignedString(
                            Long.parseUnsignedLong(frame.group(1), 16), 16));
                } else if (backtrace && !line.trim().isEmpty()) break;
            }
        }
        return new NativeCrashTrace(frames.isEmpty() ? "no_frames" : "text", frames, signal);
    }

    private static void addFrame(List<String> frames, String module, String offset) {
        String file = module.substring(Math.max(module.lastIndexOf('/'), module.lastIndexOf('!')) + 1);
        if (MODULE.matcher(file).matches()) frames.add(file + "+0x" + offset);
    }

    private static final class Proto {
        private final InputStream input;
        private int remaining;

        Proto(InputStream input, int remaining) {
            this.input = input;
            this.remaining = remaining;
        }

        int tag() throws IOException {
            int first = next();
            if (first < 0) return 0;
            long tag = varint(first);
            if (tag <= 0 || tag > Integer.MAX_VALUE) throw new IOException("invalid field");
            return (int)tag;
        }

        long number() throws IOException { return varint(next()); }

        private int next() throws IOException {
            if (remaining == 0) return -1;
            int value = input.read();
            if (value >= 0) remaining--;
            return value;
        }

        private long varint(int part) throws IOException {
            long value = 0;
            for (int shift = 0; shift < 64 && part >= 0; shift += 7, part = next()) {
                value |= (long)(part & 127) << shift;
                if (part < 128) return value;
            }
            throw new EOFException("truncated varint");
        }

        private int length(long n) throws IOException {
            if (n < 0 || n > remaining) throw new EOFException("field exceeds trace limit");
            return (int)n;
        }

        private byte[] bytes(int max) throws IOException {
            int size = length(number());
            if (size > max) { advance(size); return new byte[0]; }
            byte[] value = new byte[size];
            for (int start = 0, n; start < size; start += n) {
                n = input.read(value, start, size - start);
                if (n <= 0) throw new EOFException("truncated message");
            }
            remaining -= size;
            return value;
        }

        Proto message(int max) throws IOException {
            byte[] value = bytes(max);
            return new Proto(new ByteArrayInputStream(value), value.length);
        }

        String string() throws IOException { return new String(bytes(1024), StandardCharsets.UTF_8); }

        void skip(int tag) throws IOException {
            switch (tag & 7) {
                case 0: number(); break;
                case 1: advance(8); break;
                case 2: advance(length(number())); break;
                case 5: advance(4); break;
                default: throw new IOException("unsupported wire type");
            }
        }

        private void advance(int n) throws IOException {
            int size = length(n);
            while (n > 0) {
                long skipped = input.skip(n);
                if (skipped > 0) n -= (int)skipped;
                else if (input.read() == -1) throw new EOFException("truncated field");
                else n--;
            }
            remaining -= size;
        }
    }
}
