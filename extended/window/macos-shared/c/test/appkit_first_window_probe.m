// How long AppKit alone takes to make a process's first window, with no Kotlin, Compose or Skia
// in the program. The renderer's first window spends most of its time in the same step
// (compose-rust#1250), so CI runs this beside it, each from an emptied file cache.
//
//   clang -fobjc-arc -O1 -o probe appkit_first_window_probe.m \
//     -framework AppKit -framework Metal -framework QuartzCore
//
// It takes the steps in the order the renderer's test does: the application, the Metal device,
// the layer, then the window. No window is shown.
#import <AppKit/AppKit.h>
#import <Metal/Metal.h>
#import <QuartzCore/QuartzCore.h>
#include <time.h>

static double millis(void) {
    return clock_gettime_nsec_np(CLOCK_UPTIME_RAW) / 1e6;
}

static NSWindow *makeWindow(void) {
    NSWindowStyleMask style = NSWindowStyleMaskTitled | NSWindowStyleMaskClosable |
        NSWindowStyleMaskMiniaturizable | NSWindowStyleMaskResizable |
        NSWindowStyleMaskFullSizeContentView;
    return [[NSWindow alloc] initWithContentRect:NSMakeRect(0, 0, 320, 200)
                                       styleMask:style
                                         backing:NSBackingStoreBuffered
                                           defer:YES];
}

int main(void) {
    @autoreleasepool {
        double start = millis();
        [NSApplication sharedApplication];
        double application = millis();
        id<MTLDevice> device = MTLCreateSystemDefaultDevice();
        id<MTLCommandQueue> queue = [device newCommandQueue];
        double metal = millis();
        CAMetalLayer *layer = [CAMetalLayer layer];
        layer.device = device;
        double layered = millis();
        NSWindow *first = makeWindow();
        double firstMade = millis();
        NSWindow *second = makeWindow();
        double secondMade = millis();
        if (queue == nil || first == nil || second == nil) {
            fprintf(stderr, "no Metal queue or no window\n");
            return 1;
        }
        printf("AppKit alone, ms each: Application %.1f, Metal %.1f, Layer %.1f, "
               "FirstWindow %.1f, SecondWindow %.1f\n",
               application - start, metal - application, layered - metal,
               firstMade - layered, secondMade - firstMade);
    }
    return 0;
}
