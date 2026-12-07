package com.example.videobrowseassistant;

/** In-memory, explicitly armed, single-use inspection state. No preferences or automatic rearming. */
final class PageProbeState {
    static final long REQUEST_MS = 45_000L;
    static final long RESULT_MS = 10 * 60_000L;

    enum Status {
        IDLE, ARMED, CAPTURING, CAPTURED, EXPIRED, REJECTED
    }

    static final class Request {
        final String target;
        final String requiredClass;
        final boolean synthetic;
        final long deadline;

        Request(String target, String requiredClass, boolean synthetic, long deadline) {
            this.target = target;
            this.requiredClass = requiredClass;
            this.synthetic = synthetic;
            this.deadline = deadline;
        }
    }

    private boolean connected;
    private Status status = Status.IDLE;
    private Request request;
    private PageStructure result;
    private long resultDeadline;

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
        if (!connected || target == null || ownPackage == null || now < 0) {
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
        clear();
        request = new Request(target, synthetic ? PageProbeDemoActivity.class.getName() : "",
                synthetic, now + REQUEST_MS);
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

    synchronized void clear() {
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
}
