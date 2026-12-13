#ifndef DXC_WIN32_MEDIA_QUEUE_H
#define DXC_WIN32_MEDIA_QUEUE_H

#include <windows.h>
#include <stdint.h>

// The presses of the media transport controls (win32_media_controls.c), on their way from the
// system's threads, where the Windows Runtime calls the handlers, to the UI thread, which takes
// them with dxc_media_controls_next_event.
//
// A fixed ring under a slim lock: a handler never allocates, and a queue nobody drains cannot
// grow. Full, it forgets its oldest press, since the newest seek is the one the user wants.
// Kept apart from the controls so the MSVC test checks it without the Windows Runtime.

enum {
    DXC_MEDIA_NONE = 0,
    DXC_MEDIA_PLAY = 1,
    DXC_MEDIA_PAUSE = 2,
    // The play/pause toggle. Windows does not send one: its play/pause key arrives as Play or
    // Pause, whichever the status given to dxc_media_controls_update makes the opposite. Kept
    // so the numbers are the renderer's on every desktop.
    DXC_MEDIA_TOGGLE = 3,
    // Seek to the value, in milliseconds from the start.
    DXC_MEDIA_SEEK = 4,
    // Skip by the value, in milliseconds, negative backwards.
    DXC_MEDIA_SKIP = 5,
};

#define DXC_MEDIA_QUEUE_CAPACITY 64

struct dxc_media_queue {
    SRWLOCK lock;
    uint32_t head;
    uint32_t count;
    int32_t kinds[DXC_MEDIA_QUEUE_CAPACITY];
    int64_t values[DXC_MEDIA_QUEUE_CAPACITY];
};

#define DXC_MEDIA_QUEUE_INIT {SRWLOCK_INIT, 0, 0, {0}, {0}}

/** Queues one press. Any thread. */
static inline void dxc_media_queue_push(struct dxc_media_queue *queue, int32_t kind, int64_t value) {
    AcquireSRWLockExclusive(&queue->lock);
    if (queue->count == DXC_MEDIA_QUEUE_CAPACITY) {
        queue->head = (queue->head + 1) % DXC_MEDIA_QUEUE_CAPACITY;
        queue->count--;
    }
    uint32_t at = (queue->head + queue->count) % DXC_MEDIA_QUEUE_CAPACITY;
    queue->kinds[at] = kind;
    queue->values[at] = value;
    queue->count++;
    ReleaseSRWLockExclusive(&queue->lock);
}

/** Takes the oldest press: its kind, and its value in [value]. 0, with [value] untouched, when none. */
static inline int32_t dxc_media_queue_pop(struct dxc_media_queue *queue, int64_t *value) {
    int32_t kind = DXC_MEDIA_NONE;
    AcquireSRWLockExclusive(&queue->lock);
    if (queue->count > 0) {
        kind = queue->kinds[queue->head];
        if (value != NULL) *value = queue->values[queue->head];
        queue->head = (queue->head + 1) % DXC_MEDIA_QUEUE_CAPACITY;
        queue->count--;
    }
    ReleaseSRWLockExclusive(&queue->lock);
    return kind;
}

#endif
