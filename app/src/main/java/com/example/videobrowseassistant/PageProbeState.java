package com.example.videobrowseassistant;

/** In-memory, explicitly armed, single-use inspection state. No preferences or automatic rearming. */
final class PageProbeState {
    static final long REQUEST_MS = 45_000L;
    static final long RESULT_MS = 10 * 60_000L;
    static final int MAX_SCREENSHOT_BYTES = 5 * 1024 * 1024;

    enum Status { IDLE, ARMED, CAPTURING, CAPTURED, EXPIRED, REJECTED }
    enum ScreenshotStatus { IDLE, ARMED, CAPTURING, CAPTURED, EXPIRED, REJECTED }

    static final class Request {
        final String target;
        final String requiredClass;
        final boolean synthetic;
        final boolean inspectInteractionControls;
        final long deadline;
        Request(String target, String requiredClass, boolean synthetic, boolean inspectInteractionControls,
                long deadline) {
            this.target = target;
            this.requiredClass = requiredClass;
            this.synthetic = synthetic;
            this.inspectInteractionControls = inspectInteractionControls;
            this.deadline = deadline;
        }
    }

    static final class ScreenshotRequest {
        final String target;
        final long deadline;
        ScreenshotRequest(String target, long deadline) {
            this.target = target;
            this.deadline = deadline;
        }
    }

    private boolean connected;
    private Status status = Status.IDLE;
    private Request request;
    private PageStructure result;
    private long resultDeadline;
    private ScreenshotRequest screenshotRequest;
    private boolean screenshotCapturing;
    private byte[] screenshotJpeg;
    private long screenshotDeadline;
    private String screenshotError = "";
    private boolean ocrRunning;
    private String ocrText = "";
    private String ocrError = "";
    private long screenshotRevision;

    synchronized void connect() {
        clear();
        connected = true;
    }

    synchronized void disconnect() {
        clear();
        connected = false;
    }

    synchronized boolean isConnected() {
        return connected;
    }

    synchronized boolean arm(String target, String ownPackage, long now) {
        return arm(target, ownPackage, now, false);
    }

    synchronized boolean arm(String target, String ownPackage, long now, boolean inspectInteractionControls) {
        if (!connected || target == null || ownPackage == null || now < 0) {
            return false;
        }
        if (inspectInteractionControls && (!BuildConfig.DEBUG || !Platform.DOUYIN.packageName.equals(target))) {
            return false;
        }
        expire(now);
        if (status == Status.ARMED || status == Status.CAPTURING) {
            return false;
        }
        boolean synthetic = target.equals(ownPackage);
        if (!synthetic && PreviewPlatformPolicy.readiness(target)
                == PreviewPlatformPolicy.Readiness.UNSUPPORTED) {
            return false;
        }
        clearStructure();
        request = new Request(target, synthetic ? PageProbeDemoActivity.class.getName() : "",
                synthetic, inspectInteractionControls, now + REQUEST_MS);
        status = Status.ARMED;
        return true;
    }

    synchronized Request take(String eventPackage, String eventClass, long now) {
        expire(now);
        if (!connected || status != Status.ARMED || request == null
                || !request.target.equals(eventPackage)) {
            return null;
        }
        if (!request.requiredClass.isEmpty() && !request.requiredClass.equals(eventClass)) {
            return null;
        }
        status = Status.CAPTURING;
        return request;
    }

    synchronized void finish(Request token, PageStructure value, long now) {
        if (token == null || request != token || status != Status.CAPTURING) {
            return;
        }
        request = null;
        if (!connected || now >= token.deadline || value == null
                || !token.target.equals(value.target) || token.synthetic != value.synthetic) {
            status = Status.REJECTED;
            return;
        }
        result = value;
        resultDeadline = now + RESULT_MS;
        status = Status.CAPTURED;
    }

    synchronized Status status(long now) {
        expire(now);
        return status;
    }

    synchronized PageStructure result(long now) {
        expire(now);
        return result;
    }

    synchronized boolean armScreenshot(String target, String ownPackage, long now) {
        if (!connected || target == null || ownPackage == null || now < 0) {
            return false;
        }
        expireScreenshot(now);
        if (screenshotRequest != null) {
            return false;
        }
        boolean synthetic = target.equals(ownPackage);
        if (!synthetic && PreviewPlatformPolicy.readiness(target)
                == PreviewPlatformPolicy.Readiness.UNSUPPORTED) {
            return false;
        }
        screenshotJpeg = null;
        screenshotDeadline = 0L;
        screenshotError = "";
        screenshotCapturing = false;
        ocrRunning = false;
        ocrText = "";
        ocrError = "";
        screenshotRequest = new ScreenshotRequest(target, now + REQUEST_MS);
        screenshotRevision++;
        return true;
    }

    synchronized ScreenshotRequest takeScreenshot(String eventPackage, long now) {
        expireScreenshot(now);
        if (!connected || screenshotRequest == null || screenshotCapturing
                || !screenshotRequest.target.equals(eventPackage)) {
            return null;
        }
        screenshotCapturing = true;
        screenshotRevision++;
        return screenshotRequest;
    }

    synchronized void finishScreenshot(ScreenshotRequest token, byte[] jpeg, String error, long now) {
        if (token == null || screenshotRequest != token || !screenshotCapturing) {
            return;
        }
        screenshotRequest = null;
        screenshotCapturing = false;
        if (!connected || now >= token.deadline || jpeg == null || jpeg.length == 0
                || jpeg.length > MAX_SCREENSHOT_BYTES) {
            screenshotJpeg = null;
            screenshotError = error == null || error.isEmpty() ? "截图结果无效或已过期。" : error;
            screenshotRevision++;
            return;
        }
        screenshotJpeg = jpeg.clone();
        screenshotDeadline = now + RESULT_MS;
        screenshotError = "";
        ocrRunning = false;
        ocrText = "";
        ocrError = "";
        screenshotRevision++;
    }

    synchronized ScreenshotStatus screenshotStatus(long now) {
        expireScreenshot(now);
        if (screenshotRequest != null) {
            return screenshotCapturing ? ScreenshotStatus.CAPTURING : ScreenshotStatus.ARMED;
        }
        if (screenshotJpeg != null) {
            return ScreenshotStatus.CAPTURED;
        }
        return screenshotError.isEmpty() ? ScreenshotStatus.IDLE
                : screenshotError.startsWith("过期") ? ScreenshotStatus.EXPIRED : ScreenshotStatus.REJECTED;
    }

    synchronized byte[] screenshot(long now) {
        expireScreenshot(now);
        return screenshotJpeg == null ? null : screenshotJpeg.clone();
    }

    synchronized String screenshotError(long now) {
        expireScreenshot(now);
        return screenshotError;
    }

    synchronized boolean beginOcr(long now) {
        expireScreenshot(now);
        if (screenshotJpeg == null || ocrRunning) {
            return false;
        }
        ocrRunning = true;
        ocrText = "";
        ocrError = "";
        screenshotRevision++;
        return true;
    }

    synchronized void finishOcr(String text, String error) {
        if (!ocrRunning) {
            return;
        }
        ocrRunning = false;
        String clean = InteractionSession.normalize(text, InteractionSession.MAX_CONTEXT_CHARS);
        if (clean.length() < 8) {
            ocrText = "";
            ocrError = error == null || error.isEmpty() ? "未识别到足够的页面文字。" : error;
        } else {
            ocrText = clean;
            ocrError = "";
        }
        screenshotRevision++;
    }

    synchronized boolean isOcrRunning() {
        return ocrRunning;
    }

    synchronized String ocrText(long now) {
        expireScreenshot(now);
        return ocrText;
    }

    synchronized String ocrError(long now) {
        expireScreenshot(now);
        return ocrError;
    }

    synchronized long screenshotRevision() {
        return screenshotRevision;
    }

    synchronized void cancelScreenshot() {
        screenshotRequest = null;
        screenshotCapturing = false;
        screenshotJpeg = null;
        screenshotDeadline = 0L;
        screenshotError = "";
        ocrRunning = false;
        ocrText = "";
        ocrError = "";
        screenshotRevision++;
    }

    synchronized void clear() {
        clearStructure();
        cancelScreenshot();
    }

    private void clearStructure() {
        request = null;
        result = null;
        resultDeadline = 0L;
        status = Status.IDLE;
    }

    private void expire(long now) {
        if (request != null && now >= request.deadline) {
            request = null;
            status = Status.EXPIRED;
        }
        if (result != null && now >= resultDeadline) {
            result = null;
            status = Status.EXPIRED;
        }
    }

    private void expireScreenshot(long now) {
        if (screenshotRequest != null && now >= screenshotRequest.deadline) {
            screenshotRequest = null;
            screenshotCapturing = false;
            screenshotJpeg = null;
            screenshotError = "过期：截图请求已超过45秒。";
            ocrRunning = false;
            ocrText = "";
            ocrError = "";
            screenshotRevision++;
        }
        if (screenshotJpeg != null && now >= screenshotDeadline) {
            screenshotJpeg = null;
            screenshotDeadline = 0L;
            screenshotError = "过期：截图已自动清除。";
            ocrRunning = false;
            ocrText = "";
            ocrError = "";
            screenshotRevision++;
        }
    }
}
