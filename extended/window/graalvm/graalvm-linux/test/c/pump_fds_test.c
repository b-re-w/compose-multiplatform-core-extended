/*
 * dxc_native_pump_fds: the descriptors a caller adds (a WebView host's, compose-rust #1127)
 * end the wait the way an X event does, and are left unread.
 *
 * A probe thread writes a pipe while the window's thread waits with a 1000 ms timeout; the
 * pump must return well before that (asserted under 200 ms, for a shared CI machine), and the
 * byte must still be in the pipe. With no extra descriptors the wait is what it always was:
 * nothing ready, it runs out its timeout. Needs a display (CI runs it under Xvfb).
 */
#include "../../c/x11_window.c"

#include <poll.h>
#include <pthread.h>

static int pipe_ends[2];

static long long now_millis(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (long long)t.tv_sec * 1000LL + t.tv_nsec / 1000000LL;
}

static void *probe(void *unused) {
    (void)unused;
    /* Long enough that the window's thread is blocked in its wait, not on its way in. */
    struct timespec pause = {0, 50 * 1000 * 1000};
    nanosleep(&pause, NULL);
    char byte = 1;
    ssize_t written = write(pipe_ends[1], &byte, 1);
    (void)written;
    return NULL;
}

/* Pumps until the server has nothing more to say, so the timed waits start quiet. */
static void settle(void) {
    for (int i = 0; i < 30; i++) dxc_native_pump(0.01);
}

int main(void) {
    struct dxc_native_window w;
    if (dxc_native_window_open("pump fds", 320, 240, &w) != 0) {
        fprintf(stderr, "FAIL: no window\n");
        return 1;
    }
    if (pipe(pipe_ends) != 0) {
        fprintf(stderr, "FAIL: no pipe\n");
        return 1;
    }
    int failed = 0;

    /* A readable extra descriptor ends the wait. */
    settle();
    int32_t fds[1] = {pipe_ends[0]};
    pthread_t thread;
    pthread_create(&thread, NULL, probe, NULL);
    long long start = now_millis();
    long long elapsed = 0;
    /* An X event may end a wait first; wait again until the pipe does, within the timeout. */
    for (;;) {
        dxc_native_pump_fds(1.0, fds, 1);
        elapsed = now_millis() - start;
        struct pollfd check = {pipe_ends[0], POLLIN, 0};
        if (poll(&check, 1, 0) > 0 || elapsed >= 1000) break;
    }
    pthread_join(thread, NULL);
    printf("graalvm x11 pump with an extra descriptor returned after %lld ms\n", elapsed);
    if (elapsed >= 200) {
        fprintf(stderr, "FAIL: a readable extra descriptor did not end the wait (%lld ms)\n", elapsed);
        failed = 1;
    }
    /* The pump does not read it: the byte is the caller's. */
    struct pollfd still = {pipe_ends[0], POLLIN, 0};
    if (poll(&still, 1, 0) != 1) {
        fprintf(stderr, "FAIL: the pump read the extra descriptor\n");
        failed = 1;
    }
    char byte;
    ssize_t taken = read(pipe_ends[0], &byte, 1);
    (void)taken;

    /* No extra descriptors: nothing ready, so the wait runs out as dxc_native_pump's does. */
    settle();
    start = now_millis();
    dxc_native_pump_fds(0.3, NULL, 0);
    elapsed = now_millis() - start;
    printf("graalvm x11 pump with no extra descriptors returned after %lld ms\n", elapsed);
    if (elapsed < 250) {
        fprintf(stderr, "FAIL: with no extra descriptors the wait ended early (%lld ms)\n", elapsed);
        failed = 1;
    }

    dxc_native_window_action(2);
    dxc_native_pump(0.0);
    return failed;
}
