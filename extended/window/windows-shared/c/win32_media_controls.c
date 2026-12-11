/*
 * The media transport controls on Windows: the media keys, and the Now Playing flyout the
 * volume keys show, through the Windows Runtime's SystemMediaTransportControls
 * (compose-rust #1168).
 *
 * A desktop application gets the controls of one of its windows with
 * ISystemMediaTransportControlsInterop::GetForWindow. This attaches to the application's main
 * window: the first visible, unowned top-level window of this process, the one the toasts bring
 * up (win32_notifications.c). No AppUserModelID is needed; the flyout names the application by
 * its window. A window not shown yet is not found, so dxc_media_controls_start answers 0 and
 * can be called again later; once it has attached it answers 1 every time.
 *
 * Plain C, as win32_notifications.c, and by the same means: the few Windows Runtime vtables
 * used are declared below rather than taken from the SDK's generated headers. Each lists its
 * methods in the order the ABI fixes (windows.media.idl), including the ones not called,
 * because a slot is found by its position.
 *
 * Every dxc_media_controls_* call but next_event and set_wake comes from the renderer's UI
 * thread, the window's thread. The Windows Runtime calls the ButtonPressed and
 * PlaybackPositionChangeRequested handlers on threads of its own: a press is put on a queue
 * (win32_media_queue.h) and the function given to dxc_media_controls_set_wake is called, so the
 * renderer draws the frame that takes it on the UI thread.
 */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <objbase.h>
#include <roapi.h>
#include <winstring.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <wchar.h>

#include "win32_media_queue.h"

/* ---------------------------------------------------------------------------------------
 * The queue and the wake, which any thread touches.
 * ------------------------------------------------------------------------------------ */

static struct dxc_media_queue dxc_mc_queue = DXC_MEDIA_QUEUE_INIT;

/* Null until the application gives one. Read and written atomically. */
static void *volatile dxc_mc_wake;

void dxc_media_controls_set_wake(void (*wake)(void)) {
    InterlockedExchangePointer((PVOID volatile *)&dxc_mc_wake, (PVOID)wake);
}

static void dxc_mc_push(int32_t kind, int64_t value) {
    dxc_media_queue_push(&dxc_mc_queue, kind, value);
    void (*wake)(void) =
        (void (*)(void))InterlockedCompareExchangePointer((PVOID volatile *)&dxc_mc_wake, NULL, NULL);
    if (wake != NULL) wake();
}

int32_t dxc_media_controls_next_event(int64_t *value) {
    return dxc_media_queue_pop(&dxc_mc_queue, value);
}

/* ---------------------------------------------------------------------------------------
 * The Windows Runtime surface used here.
 * ------------------------------------------------------------------------------------ */

static const IID DXC_MC_IID_IUnknown =
    {0x00000000, 0x0000, 0x0000, {0xc0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46}};
static const IID DXC_MC_IID_IAgileObject =
    {0x94ea2b94, 0xe9cc, 0x49e0, {0xc0, 0xff, 0xee, 0x64, 0xca, 0x8f, 0x5b, 0x90}};
static const IID DXC_MC_IID_ISystemMediaTransportControlsInterop =
    {0xddb0472d, 0xc911, 0x4a1f, {0x86, 0xd9, 0xdc, 0x3d, 0x71, 0xa9, 0x5f, 0x5a}};
static const IID DXC_MC_IID_ISystemMediaTransportControls =
    {0x99fa3ff4, 0x1742, 0x42a6, {0x90, 0x2e, 0x08, 0x7d, 0x41, 0xf9, 0x65, 0xec}};
static const IID DXC_MC_IID_ISystemMediaTransportControls2 =
    {0xea98d2f6, 0x7f3c, 0x4af2, {0xa5, 0x86, 0x72, 0x88, 0x98, 0x08, 0xef, 0xb1}};
static const IID DXC_MC_IID_ISystemMediaTransportControlsTimelineProperties =
    {0x5125316a, 0xc3a2, 0x475b, {0x85, 0x07, 0x93, 0x53, 0x4d, 0xc8, 0x8f, 0x15}};
static const IID DXC_MC_IID_ISystemMediaTransportControlsButtonPressedEventArgs =
    {0xb7f47116, 0xa56f, 0x4dc8, {0x9e, 0x11, 0x92, 0x03, 0x1f, 0x4a, 0x87, 0xc2}};
static const IID DXC_MC_IID_IPlaybackPositionChangeRequestedEventArgs =
    {0xb4493f88, 0xeb28, 0x4961, {0x9c, 0x14, 0x33, 0x5e, 0x44, 0xf3, 0xe1, 0x25}};
/* TypedEventHandler<SystemMediaTransportControls, SystemMediaTransportControlsButtonPressedEventArgs>
 * and TypedEventHandler<SystemMediaTransportControls, PlaybackPositionChangeRequestedEventArgs>:
 * the parameterized interface ids, derived from the type signatures as the Windows Runtime does
 * (SHA-1 under its namespace 11f47ad5-7b73-42c0-abae-878b1e16adee). */
static const IID DXC_MC_IID_ButtonPressedHandler =
    {0x0557e996, 0x7b23, 0x5bae, {0xaa, 0x81, 0xea, 0x0d, 0x67, 0x11, 0x43, 0xa4}};
static const IID DXC_MC_IID_PositionRequestedHandler =
    {0x44e34f15, 0xbdc0, 0x50a7, {0xac, 0xe4, 0x39, 0xe9, 0x1f, 0xb7, 0x53, 0xf1}};

/* Windows.Media.MediaPlaybackStatus, MediaPlaybackType and SystemMediaTransportControlsButton. */
enum { DXC_MC_STATUS_PLAYING = 3, DXC_MC_STATUS_PAUSED = 4 };
enum { DXC_MC_TYPE_MUSIC = 1 };
enum {
    DXC_MC_BUTTON_PLAY = 0,
    DXC_MC_BUTTON_PAUSE = 1,
    DXC_MC_BUTTON_FAST_FORWARD = 4,
    DXC_MC_BUTTON_REWIND = 5,
};

/* How far FastForward and Rewind skip. */
#define DXC_MC_SKIP_MS 15000

/* Windows.Foundation.TimeSpan: 100 ns ticks. One 64-bit field, so it is passed and returned as
 * an int64_t would be. EventRegistrationToken likewise. */
typedef struct { int64_t duration; } DxcMcTimeSpan;
typedef struct { int64_t value; } DxcMcEventToken;

#define DXC_MC_INSPECTABLE_SLOTS(Self)                                                        \
    HRESULT(STDMETHODCALLTYPE *QueryInterface)(Self *, REFIID, void **);                    \
    ULONG(STDMETHODCALLTYPE *AddRef)(Self *);                                                \
    ULONG(STDMETHODCALLTYPE *Release)(Self *);                                               \
    void *GetIids;                                                                           \
    void *GetRuntimeClassName;                                                               \
    void *GetTrustLevel;

typedef struct DxcMcInspectable DxcMcInspectable;
typedef struct { DXC_MC_INSPECTABLE_SLOTS(DxcMcInspectable) } DxcMcInspectableVtbl;
struct DxcMcInspectable { const DxcMcInspectableVtbl *lpVtbl; };

/* systemmediatransportcontrolsinterop.idl: derives from IInspectable. */
typedef struct DxcMcInterop DxcMcInterop;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcInterop)
    HRESULT(STDMETHODCALLTYPE *GetForWindow)(DxcMcInterop *, HWND, REFIID, void **);
} DxcMcInteropVtbl;
struct DxcMcInterop { const DxcMcInteropVtbl *lpVtbl; };

typedef struct DxcMcMusicProperties DxcMcMusicProperties;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcMusicProperties)
    void *get_Title;
    HRESULT(STDMETHODCALLTYPE *put_Title)(DxcMcMusicProperties *, HSTRING);
    void *get_AlbumArtist;
    void *put_AlbumArtist;
    void *get_Artist;
    void *put_Artist;
} DxcMcMusicPropertiesVtbl;
struct DxcMcMusicProperties { const DxcMcMusicPropertiesVtbl *lpVtbl; };

typedef struct DxcMcDisplayUpdater DxcMcDisplayUpdater;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcDisplayUpdater)
    void *get_Type;
    HRESULT(STDMETHODCALLTYPE *put_Type)(DxcMcDisplayUpdater *, int32_t);
    void *get_AppMediaId;
    void *put_AppMediaId;
    void *get_Thumbnail;
    void *put_Thumbnail;
    HRESULT(STDMETHODCALLTYPE *get_MusicProperties)(DxcMcDisplayUpdater *, DxcMcMusicProperties **);
    void *get_VideoProperties;
    void *get_ImageProperties;
    void *CopyFromFileAsync;
    HRESULT(STDMETHODCALLTYPE *ClearAll)(DxcMcDisplayUpdater *);
    HRESULT(STDMETHODCALLTYPE *Update)(DxcMcDisplayUpdater *);
} DxcMcDisplayUpdaterVtbl;
struct DxcMcDisplayUpdater { const DxcMcDisplayUpdaterVtbl *lpVtbl; };

typedef struct DxcMcControls DxcMcControls;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcControls)
    void *get_PlaybackStatus;
    HRESULT(STDMETHODCALLTYPE *put_PlaybackStatus)(DxcMcControls *, int32_t);
    HRESULT(STDMETHODCALLTYPE *get_DisplayUpdater)(DxcMcControls *, DxcMcDisplayUpdater **);
    void *get_SoundLevel;
    void *get_IsEnabled;
    HRESULT(STDMETHODCALLTYPE *put_IsEnabled)(DxcMcControls *, uint8_t);
    void *get_IsPlayEnabled;
    HRESULT(STDMETHODCALLTYPE *put_IsPlayEnabled)(DxcMcControls *, uint8_t);
    void *get_IsStopEnabled;
    void *put_IsStopEnabled;
    void *get_IsPauseEnabled;
    HRESULT(STDMETHODCALLTYPE *put_IsPauseEnabled)(DxcMcControls *, uint8_t);
    void *get_IsRecordEnabled;
    void *put_IsRecordEnabled;
    void *get_IsFastForwardEnabled;
    HRESULT(STDMETHODCALLTYPE *put_IsFastForwardEnabled)(DxcMcControls *, uint8_t);
    void *get_IsRewindEnabled;
    HRESULT(STDMETHODCALLTYPE *put_IsRewindEnabled)(DxcMcControls *, uint8_t);
    void *get_IsPreviousEnabled;
    void *put_IsPreviousEnabled;
    void *get_IsNextEnabled;
    void *put_IsNextEnabled;
    void *get_IsChannelUpEnabled;
    void *put_IsChannelUpEnabled;
    void *get_IsChannelDownEnabled;
    void *put_IsChannelDownEnabled;
    HRESULT(STDMETHODCALLTYPE *add_ButtonPressed)(DxcMcControls *, void *, DxcMcEventToken *);
    void *remove_ButtonPressed;
    void *add_PropertyChanged;
    void *remove_PropertyChanged;
} DxcMcControlsVtbl;
struct DxcMcControls { const DxcMcControlsVtbl *lpVtbl; };

typedef struct DxcMcTimeline DxcMcTimeline;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcTimeline)
    void *get_StartTime;
    HRESULT(STDMETHODCALLTYPE *put_StartTime)(DxcMcTimeline *, DxcMcTimeSpan);
    void *get_EndTime;
    HRESULT(STDMETHODCALLTYPE *put_EndTime)(DxcMcTimeline *, DxcMcTimeSpan);
    void *get_MinSeekTime;
    HRESULT(STDMETHODCALLTYPE *put_MinSeekTime)(DxcMcTimeline *, DxcMcTimeSpan);
    void *get_MaxSeekTime;
    HRESULT(STDMETHODCALLTYPE *put_MaxSeekTime)(DxcMcTimeline *, DxcMcTimeSpan);
    void *get_Position;
    HRESULT(STDMETHODCALLTYPE *put_Position)(DxcMcTimeline *, DxcMcTimeSpan);
} DxcMcTimelineVtbl;
struct DxcMcTimeline { const DxcMcTimelineVtbl *lpVtbl; };

typedef struct DxcMcControls2 DxcMcControls2;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcControls2)
    void *get_AutoRepeatMode;
    void *put_AutoRepeatMode;
    void *get_ShuffleEnabled;
    void *put_ShuffleEnabled;
    void *get_PlaybackRate;
    HRESULT(STDMETHODCALLTYPE *put_PlaybackRate)(DxcMcControls2 *, double);
    HRESULT(STDMETHODCALLTYPE *UpdateTimelineProperties)(DxcMcControls2 *, DxcMcTimeline *);
    HRESULT(STDMETHODCALLTYPE *add_PlaybackPositionChangeRequested)(DxcMcControls2 *, void *, DxcMcEventToken *);
    void *remove_PlaybackPositionChangeRequested;
    void *add_PlaybackRateChangeRequested;
    void *remove_PlaybackRateChangeRequested;
    void *add_ShuffleEnabledChangeRequested;
    void *remove_ShuffleEnabledChangeRequested;
    void *add_AutoRepeatModeChangeRequested;
    void *remove_AutoRepeatModeChangeRequested;
} DxcMcControls2Vtbl;
struct DxcMcControls2 { const DxcMcControls2Vtbl *lpVtbl; };

typedef struct DxcMcButtonArgs DxcMcButtonArgs;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcButtonArgs)
    HRESULT(STDMETHODCALLTYPE *get_Button)(DxcMcButtonArgs *, int32_t *);
} DxcMcButtonArgsVtbl;
struct DxcMcButtonArgs { const DxcMcButtonArgsVtbl *lpVtbl; };

typedef struct DxcMcPositionArgs DxcMcPositionArgs;
typedef struct {
    DXC_MC_INSPECTABLE_SLOTS(DxcMcPositionArgs)
    HRESULT(STDMETHODCALLTYPE *get_RequestedPlaybackPosition)(DxcMcPositionArgs *, DxcMcTimeSpan *);
} DxcMcPositionArgsVtbl;
struct DxcMcPositionArgs { const DxcMcPositionArgsVtbl *lpVtbl; };

#define DXC_MC_RELEASE(object)                                                                \
    do {                                                                                     \
        if ((object) != NULL) {                                                              \
            (object)->lpVtbl->Release(object);                                               \
            (object) = NULL;                                                                 \
        }                                                                                    \
    } while (0)

/* ---------------------------------------------------------------------------------------
 * The handlers: static objects, alive for the life of the process. Both are agile, so the
 * Windows Runtime calls them on its own threads without marshalling to the UI thread.
 * ------------------------------------------------------------------------------------ */

typedef struct DxcMcHandler DxcMcHandler;
typedef struct {
    HRESULT(STDMETHODCALLTYPE *QueryInterface)(DxcMcHandler *, REFIID, void **);
    ULONG(STDMETHODCALLTYPE *AddRef)(DxcMcHandler *);
    ULONG(STDMETHODCALLTYPE *Release)(DxcMcHandler *);
    HRESULT(STDMETHODCALLTYPE *Invoke)(DxcMcHandler *, DxcMcInspectable *, DxcMcInspectable *);
} DxcMcHandlerVtbl;
struct DxcMcHandler {
    const DxcMcHandlerVtbl *lpVtbl;
    const IID *iid;
};

static HRESULT STDMETHODCALLTYPE dxc_mc_handler_query(DxcMcHandler *self, REFIID iid, void **out) {
    if (out == NULL) return E_POINTER;
    if (IsEqualIID(iid, &DXC_MC_IID_IUnknown) || IsEqualIID(iid, &DXC_MC_IID_IAgileObject) ||
        IsEqualIID(iid, self->iid)) {
        *out = self;
        return S_OK;
    }
    *out = NULL;
    return E_NOINTERFACE;
}

/* Static, so it is never freed and counting means nothing. */
static ULONG STDMETHODCALLTYPE dxc_mc_handler_add_ref(DxcMcHandler *self) { (void)self; return 2; }
static ULONG STDMETHODCALLTYPE dxc_mc_handler_release(DxcMcHandler *self) { (void)self; return 1; }

static HRESULT STDMETHODCALLTYPE dxc_mc_button_invoke(DxcMcHandler *self, DxcMcInspectable *sender,
                                                      DxcMcInspectable *args) {
    (void)self;
    (void)sender;
    if (args == NULL) return S_OK;
    DxcMcButtonArgs *pressed = NULL;
    if (FAILED(args->lpVtbl->QueryInterface(
            args, &DXC_MC_IID_ISystemMediaTransportControlsButtonPressedEventArgs, (void **)&pressed))) {
        return S_OK;
    }
    int32_t button = -1;
    if (SUCCEEDED(pressed->lpVtbl->get_Button(pressed, &button))) {
        switch (button) {
        case DXC_MC_BUTTON_PLAY: dxc_mc_push(DXC_MEDIA_PLAY, 0); break;
        case DXC_MC_BUTTON_PAUSE: dxc_mc_push(DXC_MEDIA_PAUSE, 0); break;
        case DXC_MC_BUTTON_FAST_FORWARD: dxc_mc_push(DXC_MEDIA_SKIP, DXC_MC_SKIP_MS); break;
        case DXC_MC_BUTTON_REWIND: dxc_mc_push(DXC_MEDIA_SKIP, -DXC_MC_SKIP_MS); break;
        default: break;
        }
    }
    DXC_MC_RELEASE(pressed);
    return S_OK;
}

static HRESULT STDMETHODCALLTYPE dxc_mc_position_invoke(DxcMcHandler *self, DxcMcInspectable *sender,
                                                        DxcMcInspectable *args) {
    (void)self;
    (void)sender;
    if (args == NULL) return S_OK;
    DxcMcPositionArgs *requested = NULL;
    if (FAILED(args->lpVtbl->QueryInterface(
            args, &DXC_MC_IID_IPlaybackPositionChangeRequestedEventArgs, (void **)&requested))) {
        return S_OK;
    }
    DxcMcTimeSpan position = {0};
    if (SUCCEEDED(requested->lpVtbl->get_RequestedPlaybackPosition(requested, &position))) {
        int64_t ms = position.duration / 10000;
        dxc_mc_push(DXC_MEDIA_SEEK, ms < 0 ? 0 : ms);
    }
    DXC_MC_RELEASE(requested);
    return S_OK;
}

static const DxcMcHandlerVtbl dxc_mc_button_vtbl = {
    dxc_mc_handler_query, dxc_mc_handler_add_ref, dxc_mc_handler_release, dxc_mc_button_invoke,
};
static const DxcMcHandlerVtbl dxc_mc_position_vtbl = {
    dxc_mc_handler_query, dxc_mc_handler_add_ref, dxc_mc_handler_release, dxc_mc_position_invoke,
};
static DxcMcHandler dxc_mc_button_handler = {&dxc_mc_button_vtbl, &DXC_MC_IID_ButtonPressedHandler};
static DxcMcHandler dxc_mc_position_handler = {&dxc_mc_position_vtbl, &DXC_MC_IID_PositionRequestedHandler};

/* ---------------------------------------------------------------------------------------
 * State. Touched only on the UI thread.
 * ------------------------------------------------------------------------------------ */

static DxcMcControls *dxc_mc_controls;
/* Null on a system without the second interface (before Windows 10 1607): no timeline, no
 * rate, no seeking, the buttons still work. */
static DxcMcControls2 *dxc_mc_controls2;
static DxcMcTimeline *dxc_mc_timeline;
/* What the flyout shows now, so an update that changes only the position does not redo it. */
static wchar_t *dxc_mc_title;

static BOOL CALLBACK dxc_mc_find_window(HWND window, LPARAM found) {
    DWORD process = 0;
    GetWindowThreadProcessId(window, &process);
    if (process == GetCurrentProcessId() && IsWindowVisible(window) &&
        GetWindow(window, GW_OWNER) == NULL) {
        *(HWND *)found = window;
        return FALSE;
    }
    return TRUE;
}

static HSTRING dxc_mc_hstring(const wchar_t *text) {
    HSTRING value = NULL;
    if (FAILED(WindowsCreateString(text, (UINT32)wcslen(text), &value))) value = NULL;
    return value;
}

/* UTF-8 to a freshly allocated UTF-16 string; "" for null. Null only when out of memory. */
static wchar_t *dxc_mc_wide(const char *text) {
    if (text == NULL) text = "";
    int length = MultiByteToWideChar(CP_UTF8, 0, text, -1, NULL, 0);
    if (length <= 0) length = 1;
    wchar_t *wide = calloc((size_t)length, sizeof(wchar_t));
    if (wide != NULL && length > 1) MultiByteToWideChar(CP_UTF8, 0, text, -1, wide, length);
    return wide;
}

static DxcMcTimeSpan dxc_mc_ticks(int64_t ms) {
    DxcMcTimeSpan span;
    if (ms < 0) ms = 0;
    /* A TimeSpan holds about 29 000 years; anything past that is clamped, not overflowed. */
    span.duration = ms > INT64_MAX / 10000 ? INT64_MAX : ms * 10000;
    return span;
}

/* ---------------------------------------------------------------------------------------
 * The names the renderer calls.
 * ------------------------------------------------------------------------------------ */

int32_t dxc_media_controls_start(void) {
    if (dxc_mc_controls != NULL) return 1;
    HWND window = NULL;
    EnumWindows(dxc_mc_find_window, (LPARAM)&window);
    if (window == NULL) return 0;
    /* As the toasts: either apartment will do, and one the toolkit already chose for this
     * thread answers that it was chosen differently, which is not a failure. */
    CoInitializeEx(NULL, COINIT_APARTMENTTHREADED);
    RoInitialize(RO_INIT_SINGLETHREADED);

    HSTRING class_name = dxc_mc_hstring(L"Windows.Media.SystemMediaTransportControls");
    DxcMcInterop *interop = NULL;
    DxcMcControls *controls = NULL;
    if (class_name != NULL &&
        SUCCEEDED(RoGetActivationFactory(class_name, &DXC_MC_IID_ISystemMediaTransportControlsInterop,
                                         (void **)&interop)) &&
        SUCCEEDED(interop->lpVtbl->GetForWindow(interop, window, &DXC_MC_IID_ISystemMediaTransportControls,
                                                (void **)&controls)) &&
        controls != NULL) {
        DxcMcEventToken token;
        if (SUCCEEDED(controls->lpVtbl->add_ButtonPressed(controls, &dxc_mc_button_handler, &token))) {
            dxc_mc_controls = controls;
            controls = NULL;
        }
    }
    DXC_MC_RELEASE(controls);
    DXC_MC_RELEASE(interop);
    if (class_name != NULL) WindowsDeleteString(class_name);
    if (dxc_mc_controls == NULL) return 0;

    dxc_mc_controls->lpVtbl->put_IsPlayEnabled(dxc_mc_controls, 1);
    dxc_mc_controls->lpVtbl->put_IsPauseEnabled(dxc_mc_controls, 1);
    dxc_mc_controls->lpVtbl->put_IsFastForwardEnabled(dxc_mc_controls, 1);
    dxc_mc_controls->lpVtbl->put_IsRewindEnabled(dxc_mc_controls, 1);
    /* Off until there is something playing to show. */
    dxc_mc_controls->lpVtbl->put_IsEnabled(dxc_mc_controls, 0);

    if (SUCCEEDED(dxc_mc_controls->lpVtbl->QueryInterface(
            dxc_mc_controls, &DXC_MC_IID_ISystemMediaTransportControls2, (void **)&dxc_mc_controls2))) {
        DxcMcEventToken token;
        dxc_mc_controls2->lpVtbl->add_PlaybackPositionChangeRequested(dxc_mc_controls2, &dxc_mc_position_handler,
                                                                      &token);
        HSTRING timeline_name = dxc_mc_hstring(L"Windows.Media.SystemMediaTransportControlsTimelineProperties");
        DxcMcInspectable *timeline = NULL;
        if (timeline_name != NULL && SUCCEEDED(RoActivateInstance(timeline_name, (IInspectable **)&timeline))) {
            timeline->lpVtbl->QueryInterface(
                timeline, &DXC_MC_IID_ISystemMediaTransportControlsTimelineProperties, (void **)&dxc_mc_timeline);
        }
        DXC_MC_RELEASE(timeline);
        if (timeline_name != NULL) WindowsDeleteString(timeline_name);
    } else {
        dxc_mc_controls2 = NULL;
    }
    return 1;
}

void dxc_media_controls_update(const char *title_utf8, int32_t playing, int64_t position_ms,
                               int64_t duration_ms, double rate) {
    if (dxc_mc_controls == NULL) return;
    DxcMcControls *controls = dxc_mc_controls;
    controls->lpVtbl->put_IsEnabled(controls, 1);
    controls->lpVtbl->put_PlaybackStatus(controls, playing ? DXC_MC_STATUS_PLAYING : DXC_MC_STATUS_PAUSED);

    wchar_t *title = dxc_mc_wide(title_utf8);
    if (title != NULL && (dxc_mc_title == NULL || wcscmp(title, dxc_mc_title) != 0)) {
        DxcMcDisplayUpdater *updater = NULL;
        DxcMcMusicProperties *music = NULL;
        HSTRING title_string = dxc_mc_hstring(title);
        if (SUCCEEDED(controls->lpVtbl->get_DisplayUpdater(controls, &updater)) && updater != NULL) {
            updater->lpVtbl->put_Type(updater, DXC_MC_TYPE_MUSIC);
            if (SUCCEEDED(updater->lpVtbl->get_MusicProperties(updater, &music)) && music != NULL) {
                music->lpVtbl->put_Title(music, title_string);
            }
            if (SUCCEEDED(updater->lpVtbl->Update(updater))) {
                free(dxc_mc_title);
                dxc_mc_title = title;
                title = NULL;
            }
        }
        DXC_MC_RELEASE(music);
        DXC_MC_RELEASE(updater);
        if (title_string != NULL) WindowsDeleteString(title_string);
    }
    free(title);

    if (dxc_mc_controls2 == NULL) return;
    if (dxc_mc_timeline != NULL) {
        if (position_ms < 0) position_ms = 0;
        /* A stream of no known length (0 or less) is a timeline as long as what has played, and
         * nothing can be sought in it. */
        int64_t end = duration_ms > 0 ? duration_ms : position_ms;
        if (position_ms > end) end = position_ms;
        dxc_mc_timeline->lpVtbl->put_StartTime(dxc_mc_timeline, dxc_mc_ticks(0));
        dxc_mc_timeline->lpVtbl->put_EndTime(dxc_mc_timeline, dxc_mc_ticks(end));
        dxc_mc_timeline->lpVtbl->put_MinSeekTime(dxc_mc_timeline, dxc_mc_ticks(0));
        dxc_mc_timeline->lpVtbl->put_MaxSeekTime(dxc_mc_timeline, dxc_mc_ticks(duration_ms > 0 ? duration_ms : 0));
        dxc_mc_timeline->lpVtbl->put_Position(dxc_mc_timeline, dxc_mc_ticks(position_ms));
        dxc_mc_controls2->lpVtbl->UpdateTimelineProperties(dxc_mc_controls2, dxc_mc_timeline);
    }
    if (rate > 0.0) dxc_mc_controls2->lpVtbl->put_PlaybackRate(dxc_mc_controls2, rate);
}

void dxc_media_controls_clear(void) {
    if (dxc_mc_controls == NULL) return;
    DxcMcControls *controls = dxc_mc_controls;
    controls->lpVtbl->put_IsEnabled(controls, 0);
    DxcMcDisplayUpdater *updater = NULL;
    if (SUCCEEDED(controls->lpVtbl->get_DisplayUpdater(controls, &updater)) && updater != NULL) {
        updater->lpVtbl->ClearAll(updater);
        updater->lpVtbl->Update(updater);
    }
    DXC_MC_RELEASE(updater);
    free(dxc_mc_title);
    dxc_mc_title = NULL;
}
