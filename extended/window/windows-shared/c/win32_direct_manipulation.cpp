// The DirectManipulation half of the Win32 window (#401), kept to one translation unit so the
// rest of the window never has to be C++, as win32_dcomp.cpp is. No exceptions, no RTTI, no STL:
// the calls here are COM, and the plain C surface in win32_direct_manipulation.h is what
// win32_window.c calls. What a status change or a content update becomes is win32_pan.h's.
//
// The order and the configuration are Chromium's (direct_manipulation_helper_win.cc,
// direct_manipulation_event_handler_win.cc) without SCALING, since pinch is not read here, and
// without TRANSLATION_INERTIA: Compose flings on the lift itself, so the lift is a single
// RUNNING -> READY and no inertia has to be updated and thrown away.
//
// Built with: cl /c /O2 /std:c++17 /GR- /EHs-c- /W3 win32_direct_manipulation.cpp

#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif

#include "win32_direct_manipulation.h"
#include "win32_pan.h"

#include <directmanipulation.h>
#include <new>
#include <stdio.h>
#include <stdlib.h>

static_assert(DXC_DM_BUILDING == DIRECTMANIPULATION_BUILDING, "win32_pan.h's BUILDING is the SDK's");
static_assert(DXC_DM_ENABLED == DIRECTMANIPULATION_ENABLED, "win32_pan.h's ENABLED is the SDK's");
static_assert(DXC_DM_DISABLED == DIRECTMANIPULATION_DISABLED, "win32_pan.h's DISABLED is the SDK's");
static_assert(DXC_DM_RUNNING == DIRECTMANIPULATION_RUNNING, "win32_pan.h's RUNNING is the SDK's");
static_assert(DXC_DM_INERTIA == DIRECTMANIPULATION_INERTIA, "win32_pan.h's INERTIA is the SDK's");
static_assert(DXC_DM_READY == DIRECTMANIPULATION_READY, "win32_pan.h's READY is the SDK's");
static_assert(DXC_DM_SUSPENDED == DIRECTMANIPULATION_SUSPENDED, "win32_pan.h's SUSPENDED is the SDK's");

struct dxc_dm;

/** Hears the viewport: its status, its content, and the interaction beginning and ending. */
class DxcDmHandler final : public IDirectManipulationViewportEventHandler,
                           public IDirectManipulationInteractionEventHandler {
public:
    explicit DxcDmHandler(dxc_dm *owner) : owner_(owner) {}

    // IUnknown
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void **out) override {
        if (out == nullptr) return E_POINTER;
        if (riid == __uuidof(IUnknown) || riid == __uuidof(IDirectManipulationViewportEventHandler)) {
            *out = static_cast<IDirectManipulationViewportEventHandler *>(this);
        } else if (riid == __uuidof(IDirectManipulationInteractionEventHandler)) {
            *out = static_cast<IDirectManipulationInteractionEventHandler *>(this);
        } else {
            *out = nullptr;
            return E_NOINTERFACE;
        }
        AddRef();
        return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return (ULONG)InterlockedIncrement(&refs_); }
    ULONG STDMETHODCALLTYPE Release() override {
        LONG left = InterlockedDecrement(&refs_);
        if (left == 0) delete this;
        return (ULONG)left;
    }

    // IDirectManipulationViewportEventHandler
    HRESULT STDMETHODCALLTYPE OnViewportStatusChanged(IDirectManipulationViewport *viewport,
                                                      DIRECTMANIPULATION_STATUS current,
                                                      DIRECTMANIPULATION_STATUS previous) override;
    HRESULT STDMETHODCALLTYPE OnViewportUpdated(IDirectManipulationViewport *) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE OnContentUpdated(IDirectManipulationViewport *viewport,
                                               IDirectManipulationContent *content) override;

    // IDirectManipulationInteractionEventHandler
    HRESULT STDMETHODCALLTYPE OnInteraction(IDirectManipulationViewport2 *viewport,
                                            DIRECTMANIPULATION_INTERACTION_TYPE interaction) override;

    /** Forgets the owner, which is going away; a late callback then does nothing. */
    void Detach() { owner_ = nullptr; }

private:
    LONG refs_ = 1;
    dxc_dm *owner_;
};

struct dxc_dm {
    HWND window;
    IDirectManipulationManager *manager;
    IDirectManipulationUpdateManager *update_manager;
    IDirectManipulationViewport *viewport;
    DxcDmHandler *handler;
    DWORD cookie;
    int handler_added;
    int32_t width;
    int32_t height;
    // Between OnInteraction's BEGIN and its END.
    int interacting;
    struct dxc_pan pan;
    dxc_dm_record record;
    void *context;
};

HRESULT DxcDmHandler::OnViewportStatusChanged(IDirectManipulationViewport *viewport,
                                              DIRECTMANIPULATION_STATUS current,
                                              DIRECTMANIPULATION_STATUS previous) {
    dxc_dm *dm = owner_;
    if (dm == nullptr) return S_OK;
    int32_t kinds[2];
    int32_t count = dxc_pan_status(&dm->pan, (int32_t)previous, (int32_t)current, kinds);
    for (int32_t index = 0; index < count; index++) dm->record(dm->context, kinds[index], 0.0f, 0.0f);
    // The content is put back where it started, as Chromium does, so the next gesture's
    // translation starts at zero. Its own update arrives with no pan running and sends nothing.
    if (current == DIRECTMANIPULATION_READY) {
        viewport->ZoomToRect(0.0f, 0.0f, (float)dm->width, (float)dm->height, FALSE);
    }
    return S_OK;
}

HRESULT DxcDmHandler::OnContentUpdated(IDirectManipulationViewport *, IDirectManipulationContent *content) {
    dxc_dm *dm = owner_;
    if (dm == nullptr || content == nullptr) return S_OK;
    float xform[6];
    if (FAILED(content->GetContentTransform(xform, 6))) return S_OK;
    // In client pixels, which the scene measures in; not divided by the scale.
    float x = 0.0f, y = 0.0f;
    int32_t kind = dxc_pan_content(&dm->pan, xform[4], xform[5], &x, &y);
    if (kind != 0) dm->record(dm->context, kind, x, y);
    return S_OK;
}

HRESULT DxcDmHandler::OnInteraction(IDirectManipulationViewport2 *, DIRECTMANIPULATION_INTERACTION_TYPE interaction) {
    dxc_dm *dm = owner_;
    if (dm == nullptr) return S_OK;
    if (interaction == DIRECTMANIPULATION_INTERACTION_BEGIN) dm->interacting = 1;
    if (interaction == DIRECTMANIPULATION_INTERACTION_END) dm->interacting = 0;
    return S_OK;
}

static void dxc_dm_free(dxc_dm *dm) {
    if (dm->viewport != nullptr) {
        if (dm->handler_added) dm->viewport->RemoveEventHandler(dm->cookie);
        dm->viewport->Stop();
        dm->viewport->Abandon();
        dm->viewport->Release();
    }
    if (dm->handler != nullptr) {
        dm->handler->Detach();
        dm->handler->Release();
    }
    if (dm->update_manager != nullptr) dm->update_manager->Release();
    if (dm->manager != nullptr) {
        dm->manager->Deactivate(dm->window);
        dm->manager->Release();
    }
    free(dm);
}

static dxc_dm *dxc_dm_off(dxc_dm *dm, const char *step, HRESULT hr) {
    fprintf(stderr, "compose-rust: dm: off because %s 0x%08lx\n", step, (unsigned long)hr);
    fflush(stderr);
    dxc_dm_free(dm);
    return nullptr;
}

extern "C" dxc_dm *dxc_dm_create(HWND window, int32_t width, int32_t height, dxc_dm_record record, void *context) {
    dxc_dm *dm = (dxc_dm *)calloc(1, sizeof *dm);
    if (dm == nullptr) return nullptr;
    dm->window = window;
    dm->width = width;
    dm->height = height;
    dm->record = record;
    dm->context = context;
    HRESULT hr = CoCreateInstance(__uuidof(DirectManipulationManager), nullptr, CLSCTX_INPROC_SERVER,
                                  __uuidof(IDirectManipulationManager), (void **)&dm->manager);
    if (FAILED(hr)) return dxc_dm_off(dm, "CoCreateInstance", hr);
    hr = dm->manager->GetUpdateManager(__uuidof(IDirectManipulationUpdateManager), (void **)&dm->update_manager);
    if (FAILED(hr)) return dxc_dm_off(dm, "GetUpdateManager", hr);
    hr = dm->manager->CreateViewport(nullptr, window, __uuidof(IDirectManipulationViewport), (void **)&dm->viewport);
    if (FAILED(hr)) return dxc_dm_off(dm, "CreateViewport", hr);
    DIRECTMANIPULATION_CONFIGURATION configuration = (DIRECTMANIPULATION_CONFIGURATION)(
        (int)DIRECTMANIPULATION_CONFIGURATION_INTERACTION | (int)DIRECTMANIPULATION_CONFIGURATION_TRANSLATION_X |
        (int)DIRECTMANIPULATION_CONFIGURATION_TRANSLATION_Y | (int)DIRECTMANIPULATION_CONFIGURATION_RAILS_X |
        (int)DIRECTMANIPULATION_CONFIGURATION_RAILS_Y);
    hr = dm->viewport->ActivateConfiguration(configuration);
    if (FAILED(hr)) return dxc_dm_off(dm, "ActivateConfiguration", hr);
    // The content moves only when the window calls Update.
    hr = dm->viewport->SetViewportOptions(DIRECTMANIPULATION_VIEWPORT_OPTIONS_MANUALUPDATE);
    if (FAILED(hr)) return dxc_dm_off(dm, "SetViewportOptions", hr);
    RECT rect = {0, 0, width, height};
    hr = dm->viewport->SetViewportRect(&rect);
    if (FAILED(hr)) return dxc_dm_off(dm, "SetViewportRect", hr);
    hr = dm->manager->Activate(window);
    if (FAILED(hr)) return dxc_dm_off(dm, "Activate", hr);
    hr = dm->viewport->Enable();
    if (FAILED(hr)) return dxc_dm_off(dm, "Enable", hr);
    dm->handler = new (std::nothrow) DxcDmHandler(dm);
    if (dm->handler == nullptr) return dxc_dm_off(dm, "new handler", E_OUTOFMEMORY);
    hr = dm->viewport->AddEventHandler(window, static_cast<IDirectManipulationViewportEventHandler *>(dm->handler),
                                       &dm->cookie);
    if (FAILED(hr)) return dxc_dm_off(dm, "AddEventHandler", hr);
    dm->handler_added = 1;
    hr = dm->update_manager->Update(nullptr);
    if (FAILED(hr)) return dxc_dm_off(dm, "Update", hr);
    return dm;
}

extern "C" void dxc_dm_resize(dxc_dm *dm, int32_t width, int32_t height) {
    if (dm == nullptr || width <= 0 || height <= 0) return;
    if (width == dm->width && height == dm->height) return;
    dm->width = width;
    dm->height = height;
    // Stopped first, as Chromium's SetSizeInPixels does.
    dm->viewport->Stop();
    RECT rect = {0, 0, width, height};
    dm->viewport->SetViewportRect(&rect);
}

extern "C" void dxc_dm_set_contact(dxc_dm *dm, UINT32 pointer_id) {
    if (dm == nullptr) return;
    dm->viewport->SetContact(pointer_id);
    // So RUNNING is seen in the turn the fingers moved.
    dm->update_manager->Update(nullptr);
}

extern "C" void dxc_dm_update(dxc_dm *dm) {
    if (dm == nullptr) return;
    dm->update_manager->Update(nullptr);
}

extern "C" int dxc_dm_live(const dxc_dm *dm) {
    return dm != nullptr && (dm->interacting || dm->pan.running);
}

extern "C" void dxc_dm_release(dxc_dm *dm) {
    if (dm == nullptr) return;
    dxc_dm_free(dm);
}
