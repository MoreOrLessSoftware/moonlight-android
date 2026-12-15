package com.limelight.utils;

import android.content.Context;
import android.util.Base64;

import com.limelight.LimeLog;
import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Session tracing: a host that offers it (Sunshine with MlSessionTrace) traces a session the
 * client asks it to at launch, and gives it the trace's ID. The Vulkan renderer records its
 * traces under that ID: the frame timing file (moonlight-common-c's docs/frame-timing.md), which
 * the host joins with its own trace, and its own events trace. This process's log is captured
 * from logcat meanwhile. Once the stream ends, all three are sent to the host's /sessiontrace,
 * which keeps them with its own trace of the session.
 *
 * Sending runs on a thread of its own once the stream ends, and again when the app next starts
 * for traces that couldn't be sent, until the host would no longer take them. moonlight-qt's
 * SessionTrace works the same way.
 */
public final class SessionTrace {
    // The host takes the client's parts for 15 minutes after the session ends. A little less,
    // so we don't send what it will refuse.
    private static final long UPLOAD_WINDOW_MS = 14 * 60 * 1000;
    // Long enough for a trace of an hour or so over Wi-Fi
    private static final int UPLOAD_TIMEOUT_MS = 120000;
    // Local copies of traces are kept for a week
    private static final long KEEP_MS = 7L * 24 * 60 * 60 * 1000;

    private static final String PENDING_SUFFIX = ".pending.json";
    private static final String FRAMES_SUFFIX = ".frames.csv";
    private static final String EVENTS_SUFFIX = ".events.csv";
    private static final String LOG_SUFFIX = ".log";

    private static final Object lock = new Object();
    private static String activeId;
    private static int nextSegment;
    private static File activeDirectory;
    private static Process logcat;
    private static long streamStartMs;
    private static final AtomicBoolean uploading = new AtomicBoolean();

    private SessionTrace() {}

    /**
     * Notes that a stream is starting, before the host gives it a trace ID: a traced session's
     * log starts from here, and leaves out what logcat holds from before it.
     */
    public static void streamStarting() {
        synchronized (lock) {
            streamStartMs = System.currentTimeMillis();
        }
    }

    /** The folder traces are kept in until they're sent */
    public static File directory(Context context) {
        File directory = new File(context.getFilesDir(), "session-traces");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            LimeLog.warning("Session trace: unable to create " + directory);
        }
        return directory;
    }

    /**
     * Starts recording for a session the host is tracing as traceId, or stops recording with
     * null. Also forgets a session that never got as far as ending.
     */
    public static void start(Context context, String traceId) {
        synchronized (lock) {
            stopLogcatLocked();
            activeId = traceId != null && !traceId.isEmpty() ? traceId : null;
            nextSegment = 0;
            activeDirectory = activeId != null ? directory(context) : null;
            if (activeId == null) {
                return;
            }

            LimeLog.info("Session trace " + activeId + " started");

            // This process's log, as the host keeps its own. Read from logcat, which an app may do
            // for its own process, into a file: logcat's buffer may not hold the whole stream.
            // From the stream's start (-T takes seconds since the epoch): without it, logcat
            // would also write what its buffer holds from earlier streams.
            File log = new File(activeDirectory, activeId + LOG_SUFFIX);
            long sinceMs = streamStartMs > 0 ? streamStartMs : System.currentTimeMillis();
            try {
                logcat = new ProcessBuilder("logcat", "-v", "threadtime",
                        "--pid=" + android.os.Process.myPid(),
                        "-T", String.format(Locale.US, "%d.%03d", sinceMs / 1000, sinceMs % 1000),
                        "-f", log.getAbsolutePath())
                        .redirectErrorStream(true)
                        .start();
            } catch (IOException e) {
                LimeLog.warning("Session trace: unable to capture the log: " + e);
                logcat = null;
            }
        }
    }

    /** The session being traced, or null */
    public static String activeId() {
        synchronized (lock) {
            return activeId;
        }
    }

    /**
     * The path, less its .events.csv or .frames.csv, of the trace for a renderer starting now in
     * the session being traced: each renderer of the session records a segment of its own. Null
     * when no session is being traced.
     */
    public static String nextPrefix() {
        synchronized (lock) {
            if (activeId == null) {
                return null;
            }
            int segment = nextSegment++;
            return new File(activeDirectory, segmentName(activeId, segment)).getAbsolutePath();
        }
    }

    private static String segmentName(String traceId, int segment) {
        return segment == 0 ? traceId : traceId + "-" + segment;
    }

    /**
     * Notes that the session's stream has ended, its renderer and so its trace files closed, so
     * its trace can be sent to the host it came from. Then sends it.
     */
    public static void finish(Context context, ComputerDetails.AddressTuple address, int httpsPort, String uniqueId,
                              X509Certificate serverCert, String hostName) {
        String traceId;
        int segments;
        synchronized (lock) {
            if (activeId == null) {
                return;
            }
            traceId = activeId;
            segments = nextSegment;
            stopLogcatLocked();
            activeId = null;
        }

        try {
            JSONObject record = new JSONObject();
            record.put("id", traceId);
            record.put("address", address.address);
            record.put("port", address.port);
            record.put("httpsPort", httpsPort);
            record.put("uniqueId", uniqueId);
            record.put("serverCert", serverCert != null ?
                    Base64.encodeToString(serverCert.getEncoded(), Base64.NO_WRAP) : "");
            record.put("hostName", hostName != null ? hostName : "");
            record.put("segments", segments);
            record.put("queued", System.currentTimeMillis());

            File file = new File(directory(context), traceId + PENDING_SUFFIX);
            try (OutputStream out = new FileOutputStream(file)) {
                out.write(record.toString().getBytes(StandardCharsets.UTF_8));
            }
            LimeLog.info("Session trace " + traceId + " is ready to send, " + segments + " pacing trace segments");
        } catch (Exception e) {
            LimeLog.warning("Session trace: unable to queue " + traceId + ": " + e);
            return;
        }

        uploadPending(context);
    }

    private static void stopLogcatLocked() {
        if (logcat != null) {
            // What logcat has read is written as it goes; give it a moment for the last lines
            try {
                Thread.sleep(200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            logcat.destroy();
            logcat = null;
        }
    }

    /**
     * Sends the traces that are waiting, on a thread of its own, unless that's already running.
     * A trace that can't be sent now is tried again next time, until the host would no longer
     * take it.
     */
    public static void uploadPending(Context context) {
        final Context appContext = context.getApplicationContext();
        if (!uploading.compareAndSet(false, true)) {
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                uploadAll(appContext);
            } finally {
                uploading.set(false);
            }
        }, "Session trace upload");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static void uploadAll(Context context) {
        File directory = directory(context);
        File[] records = directory.listFiles((dir, name) -> name.endsWith(PENDING_SUFFIX));
        if (records != null) {
            Arrays.sort(records, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File record : records) {
                String traceId = record.getName().substring(0, record.getName().length() - PENDING_SUFFIX.length());
                // Not the one being recorded now
                if (traceId.equals(activeId())) {
                    continue;
                }
                if (uploadTrace(context, directory, record)) {
                    if (!record.delete()) {
                        LimeLog.warning("Session trace: unable to delete " + record);
                    }
                }
            }
        }
        removeOldTraces(directory);
    }

    // Sends one waiting trace. Returns true when it's done with, sent or not.
    private static boolean uploadTrace(Context context, File directory, File recordFile) {
        JSONObject record;
        try (InputStream in = new FileInputStream(recordFile)) {
            byte[] data = new byte[(int) recordFile.length()];
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            record = new JSONObject(new String(data, 0, read, StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            LimeLog.warning("Session trace: unreadable record " + recordFile + ": " + e);
            return true;
        }

        String traceId = record.optString("id");
        long queued = record.optLong("queued");
        if (traceId.isEmpty() || System.currentTimeMillis() - queued > UPLOAD_WINDOW_MS) {
            LimeLog.info("Session trace: dropping " + traceId + ", which the host no longer takes");
            return true;
        }

        NvHTTP http;
        try {
            X509Certificate serverCert = null;
            String cert = record.optString("serverCert");
            if (!cert.isEmpty()) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(Base64.decode(cert, Base64.DEFAULT)));
            }
            http = new NvHTTP(new ComputerDetails.AddressTuple(record.getString("address"), record.getInt("port")),
                    record.optInt("httpsPort"), record.optString("uniqueId"), serverCert,
                    PlatformBinding.getCryptoProvider(context));
        } catch (Exception e) {
            LimeLog.warning("Session trace: unable to reach the host for " + traceId + ": " + e);
            return true;
        }

        LimeLog.info("Session trace: sending " + traceId + " to " + record.optString("hostName"));

        // The frame timing for the host's summary, then our own events, then the log, which the
        // host takes as the end of the trace
        int segments = record.optInt("segments");
        String[][] parts = {{"client-pacing", FRAMES_SUFFIX}, {"client-events", EVENTS_SUFFIX}};
        for (String[] part : parts) {
            for (int segment = 0; segment < segments; segment++) {
                File file = new File(directory, segmentName(traceId, segment) + part[1]);
                if (!file.exists()) {
                    continue;
                }
                int status = uploadPart(context, http, traceId, part[0], segment, file);
                if (status != 200) {
                    return isPermanentFailure(status);
                }
            }
        }
        File log = new File(directory, traceId + LOG_SUFFIX);
        if (log.exists()) {
            int status = uploadPart(context, http, traceId, "client-log", 0, log);
            if (status != 200) {
                return isPermanentFailure(status);
            }
        }

        LimeLog.info("Session trace: sent " + traceId);
        return true;
    }

    // Whether the host will never take this trace, so it shouldn't be tried again
    private static boolean isPermanentFailure(int status) {
        return status == -1 || (status >= 400 && status < 500);
    }

    // Sends one file as a part of the trace. Returns the HTTP status, 0 if no answer came, or -1
    // if the file couldn't be read.
    private static int uploadPart(Context context, NvHTTP http, String traceId, String part, int segment, File file) {
        File compressed = new File(context.getCacheDir(), "session-trace-upload.deflate");
        try {
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = new DeflaterOutputStream(new FileOutputStream(compressed), new Deflater(6), 65536)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
            }
        } catch (IOException e) {
            LimeLog.warning("Session trace: unable to read " + file + ": " + e);
            compressed.delete();
            return -1;
        }

        try {
            String query = "id=" + traceId + "&part=" + part + (segment > 0 ? "&segment=" + segment : "");
            NvHTTP.RawResponse response = http.postHttps("sessiontrace", query, compressed, "deflate", UPLOAD_TIMEOUT_MS);
            if (response.code != 200) {
                LimeLog.warning("Session trace: host answered " + response.code + " for " + part + " " + segment +
                        ": " + response.body);
            }
            return response.code;
        } catch (IOException e) {
            LimeLog.warning("Session trace: sending " + part + " " + segment + " failed: " + e);
            return 0;
        } finally {
            compressed.delete();
        }
    }

    private static void removeOldTraces(File directory) {
        long oldest = System.currentTimeMillis() - KEEP_MS;
        File[] files = directory.listFiles((dir, name) -> !name.endsWith(PENDING_SUFFIX));
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.lastModified() < oldest) {
                file.delete();
            }
        }
    }
}
