/*
 * The vertical resize probe's marker search, which is the shared file's (macos-shared/c, also
 * included by the GraalVM probe in graalvm-macos/native/appkit_vresize_probe.h). Reached from
 * this include directory, where the toolchain looks, rather than copied: there is one
 * implementation of the rule.
 */
#include "../../../../macos-shared/c/appkit_vprobe_marker.h"
