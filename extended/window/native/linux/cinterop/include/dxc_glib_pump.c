/*
 * The X11 pump's GLib iteration, split around the pump's own poll (dxc_glib_pump.h). glibpump.def
 * compiles this into the klib. GLib's types are restated here (gint and gboolean are int; GPollFD
 * is {int, ushort, ushort}, the layout of struct pollfd on Linux) so no GLib header is needed.
 */
#include <dlfcn.h>
#include <poll.h>
#include <pthread.h>
#include <stdlib.h>
#include <unistd.h>

#include "dxc_glib_pump.h"

#ifndef RTLD_NOLOAD
#define RTLD_NOLOAD 0x00004 /* glibc's value; a GNU extension, hidden without _GNU_SOURCE */
#endif

#define DXC_GLIB_LIBRARY "libglib-2.0.so.0"

typedef struct {
    int fd;
    unsigned short events;
    unsigned short revents;
} dxc_gpollfd;

static struct {
    int resolved;
    void *handle;
    void *(*context_default)(void);
    int (*acquire)(void *ctx);
    void (*release)(void *ctx);
    int (*prepare)(void *ctx, int *priority);
    int (*query)(void *ctx, int max_priority, int *timeout, dxc_gpollfd *fds, int n_fds);
    int (*check)(void *ctx, int max_priority, dxc_gpollfd *fds, int n_fds);
    void (*dispatch)(void *ctx);
} glib;

/* What dxc_glib_begin leaves for dxc_glib_end. Only the pumping thread touches it. */
static void *held;
static int held_priority;
static dxc_gpollfd *fds;
static int fds_capacity;
static int fds_count;

static int resolve(void) {
    void *handle = dlopen(DXC_GLIB_LIBRARY, RTLD_NOLOAD | RTLD_LAZY);
    if (handle == NULL) return 0;
    *(void **) &glib.context_default = dlsym(handle, "g_main_context_default");
    *(void **) &glib.acquire = dlsym(handle, "g_main_context_acquire");
    *(void **) &glib.release = dlsym(handle, "g_main_context_release");
    *(void **) &glib.prepare = dlsym(handle, "g_main_context_prepare");
    *(void **) &glib.query = dlsym(handle, "g_main_context_query");
    *(void **) &glib.check = dlsym(handle, "g_main_context_check");
    *(void **) &glib.dispatch = dlsym(handle, "g_main_context_dispatch");
    if (!(glib.context_default && glib.acquire && glib.release && glib.prepare && glib.query &&
          glib.check && glib.dispatch)) {
        dlclose(handle);
        return 0;
    }
    /* The reference is kept, so GLib stays loaded for as long as these pointers are used. */
    glib.handle = handle;
    return 1;
}

int dxc_glib_available(void) {
    if (!glib.resolved) glib.resolved = resolve();
    return glib.resolved;
}

int dxc_glib_begin(int *timeout) {
    *timeout = -1;
    if (held != NULL || !dxc_glib_available()) return -1;
    void *ctx = glib.context_default();
    if (!glib.acquire(ctx)) return -1;
    int priority = 0;
    int ready = glib.prepare(ctx, &priority);
    int glib_timeout = -1;
    int n;
    for (;;) {
        n = glib.query(ctx, priority, &glib_timeout, fds, fds_capacity);
        if (n <= fds_capacity) break;
        dxc_gpollfd *grown = realloc(fds, (size_t) n * sizeof *fds);
        if (grown == NULL) {
            n = fds_capacity;
            break;
        }
        fds = grown;
        fds_capacity = n;
    }
    held = ctx;
    held_priority = priority;
    fds_count = n;
    for (int i = 0; i < n; i++) fds[i].revents = 0;
    *timeout = ready ? 0 : glib_timeout;
    return n;
}

void dxc_glib_fds(void *out) {
    struct pollfd *into = out;
    for (int i = 0; i < fds_count; i++) {
        into[i].fd = fds[i].fd;
        into[i].events = (short) fds[i].events;
        into[i].revents = 0;
    }
}

void dxc_glib_polled(const void *in) {
    const struct pollfd *from = in;
    for (int i = 0; i < fds_count; i++) fds[i].revents = (unsigned short) from[i].revents;
}

int dxc_glib_end(int dispatch) {
    if (held == NULL) return 0;
    void *ctx = held;
    held = NULL;
    int ran = 0;
    if (glib.check(ctx, held_priority, fds, fds_count) && dispatch) {
        glib.dispatch(ctx);
        ran = 1;
    }
    glib.release(ctx);
    return ran;
}

/* --- GlibPumpTest's helpers ---------------------------------------------------------------- */

static int test_count;
static unsigned int (*g_timeout_add_p)(unsigned int, int (*)(void *), void *);
static unsigned int (*g_unix_fd_add_p)(int, unsigned int, int (*)(int, unsigned int, void *), void *);
static int (*g_source_remove_p)(unsigned int);
static void *(*g_find_source_p)(void *, unsigned int);
static unsigned int test_sources[64];
static int test_source_count;

int dxc_glib_test_load(void) {
    void *handle = dlopen(DXC_GLIB_LIBRARY, RTLD_NOW | RTLD_GLOBAL);
    if (handle == NULL) return 0;
    *(void **) &g_timeout_add_p = dlsym(handle, "g_timeout_add");
    *(void **) &g_unix_fd_add_p = dlsym(handle, "g_unix_fd_add");
    *(void **) &g_source_remove_p = dlsym(handle, "g_source_remove");
    *(void **) &g_find_source_p = dlsym(handle, "g_main_context_find_source_by_id");
    return g_timeout_add_p && g_unix_fd_add_p && g_source_remove_p && g_find_source_p &&
        dxc_glib_available();
}

static void remember(unsigned int id) {
    if (test_source_count < 64) test_sources[test_source_count++] = id;
}

static int on_timeout(void *data) {
    test_count += 1;
    void (*hook)(void) = (void (*)(void)) data;
    if (hook != NULL) hook();
    return 0; /* G_SOURCE_REMOVE */
}

void dxc_glib_test_timeout(unsigned int millis, void (*hook)(void)) {
    if (g_timeout_add_p != NULL) remember(g_timeout_add_p(millis, on_timeout, (void *) hook));
}

static int on_fd(int fd, unsigned int condition, void *data) {
    (void) condition;
    (void) data;
    char byte;
    (void) read(fd, &byte, 1);
    test_count += 1;
    return 0; /* G_SOURCE_REMOVE */
}

void dxc_glib_test_fd(int fd) {
    if (g_unix_fd_add_p != NULL) remember(g_unix_fd_add_p(fd, 1 /* G_IO_IN */, on_fd, NULL));
}

int dxc_glib_test_count(void) {
    return test_count;
}

void dxc_glib_test_reset(void) {
    /* Sources that ran removed themselves; removing one that is gone only warns, so ask first. */
    for (int i = 0; i < test_source_count; i++) {
        if (g_find_source_p != NULL && g_find_source_p(NULL, test_sources[i]) != NULL) {
            g_source_remove_p(test_sources[i]);
        }
    }
    test_source_count = 0;
    test_count = 0;
}

static pthread_t holder;
static pthread_mutex_t hold_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t hold_changed = PTHREAD_COND_INITIALIZER;
static int hold_state; /* 0 starting, 1 holding, 2 asked to stop, -1 could not acquire */

static void *hold(void *unused) {
    (void) unused;
    void *ctx = glib.context_default();
    int got = glib.acquire(ctx);
    pthread_mutex_lock(&hold_lock);
    hold_state = got ? 1 : -1;
    pthread_cond_broadcast(&hold_changed);
    while (got && hold_state != 2) pthread_cond_wait(&hold_changed, &hold_lock);
    pthread_mutex_unlock(&hold_lock);
    if (got) glib.release(ctx);
    return NULL;
}

int dxc_glib_test_hold_start(void) {
    if (!dxc_glib_available()) return 0;
    hold_state = 0;
    if (pthread_create(&holder, NULL, hold, NULL) != 0) return 0;
    pthread_mutex_lock(&hold_lock);
    while (hold_state == 0) pthread_cond_wait(&hold_changed, &hold_lock);
    int holding = hold_state == 1;
    pthread_mutex_unlock(&hold_lock);
    if (!holding) pthread_join(holder, NULL);
    return holding;
}

void dxc_glib_test_hold_stop(void) {
    pthread_mutex_lock(&hold_lock);
    if (hold_state != 1) {
        pthread_mutex_unlock(&hold_lock);
        return;
    }
    hold_state = 2;
    pthread_cond_broadcast(&hold_changed);
    pthread_mutex_unlock(&hold_lock);
    pthread_join(holder, NULL);
}
