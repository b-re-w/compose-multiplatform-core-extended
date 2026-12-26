/*
 * The native view slots' C surface, which is the shared file's (linux-shared/c, also compiled
 * into the GraalVM X11 window). Reached from this include directory, where the toolchain looks,
 * rather than copied: there is one declaration of each call.
 */
#include "../../../../linux-shared/c/x11_native_views.h"
