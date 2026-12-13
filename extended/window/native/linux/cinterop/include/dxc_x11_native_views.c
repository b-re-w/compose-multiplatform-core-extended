/*
 * The native view slots' implementation, which is the shared file's (linux-shared/c). x11.def
 * includes this after its `---`, so it is compiled into the klib; the application links only
 * -lX11 and -lXext for it.
 */
#include "../../../../linux-shared/c/x11_native_views.c"
