#ifndef DXC_WIN32_APP_IDENTITY_H
#define DXC_WIN32_APP_IDENTITY_H

#include <stddef.h>
#include <stdint.h>
#include <wchar.h>

// Which AppUserModelID a process has, decided from what Windows told it.
//
// Kept apart from the toasts like win32_scheme.h: a machine with no Windows on it can compile this
// header and check the answers.

/** STARTF_TITLEISAPPID: the title a process was started with is the shortcut's AppUserModelID. */
#define DXC_START_TITLE_IS_APP_ID 0x00001000u

/** The longest AppUserModelID Windows takes, in characters. */
#define DXC_APP_ID_LENGTH 128

/**
 * The identity of the shortcut this process was started from, or NULL. Windows hands it over with
 * the start itself, so knowing it opens no shortcut and loads nothing of the shell.
 */
static inline const wchar_t *dxc_identity_of_start(uint32_t flags, const wchar_t *title) {
    if (!(flags & DXC_START_TITLE_IS_APP_ID) || title == NULL || title[0] == L'\0') return NULL;
    for (size_t index = 0; title[index] != L'\0'; index++) {
        if (index == DXC_APP_ID_LENGTH || title[index] == L' ') return NULL;
    }
    return title;
}

/**
 * 1 when a shortcut to this executable stands for the application itself. One with arguments
 * starts something else in the same executable, such as one page of a browser, and its identity is
 * that thing's.
 */
static inline int dxc_identity_from_shortcut(const wchar_t *arguments) {
    return arguments == NULL || arguments[0] == L'\0';
}

#endif
