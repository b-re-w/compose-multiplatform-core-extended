// Probe instrument (probe/396-timing-10, PROBE_TRIPLE=1, not for merging): Windows.Graphics.Capture
// of one window, for c/test/win32_resize_probe.c. A free-threaded Direct3D11CaptureFramePool is
// polled (TryGetNextFrame) on the calling thread; every frame is copied to a staging texture and
// handed, mapped, to the probe's callback with its SystemRelativeTime in QPC milliseconds
// (SystemRelativeTime is the QPC clock in 100 ns units). WinRT through its ABI headers, no C++/WinRT.
#include <windows.h>
#include <d3d11.h>
#include <dxgi.h>
#include <inspectable.h>
#include <roapi.h>
#include <winstring.h>
#include <windows.graphics.capture.h>
#include <windows.graphics.capture.interop.h>
#include <stdint.h>
#include <stdio.h>

#include "win32_probe_wgc.h"

using namespace ABI::Windows::Graphics;
using namespace ABI::Windows::Graphics::Capture;
using namespace ABI::Windows::Graphics::DirectX::Direct3D11;

// windows.graphics.directx.direct3d11.interop.h, declared here (MinGW has no such header).
extern "C" HRESULT __stdcall CreateDirect3D11DeviceFromDXGIDevice(IDXGIDevice *dxgi, IInspectable **device);
MIDL_INTERFACE("A9B3D012-3DF2-4EE3-B8D1-8695F457D3C1")
ProbeDxgiInterfaceAccess : public IUnknown {
public:
    virtual HRESULT STDMETHODCALLTYPE GetInterface(REFIID iid, void **p) = 0;
};
static const IID probe_iid_dxgi_access = {0xA9B3D012, 0x3DF2, 0x4EE3, {0xB8, 0xD1, 0x86, 0x95, 0xF4, 0x57, 0xD3, 0xC1}};
// IGraphicsCaptureSession3 (IsBorderRequired, build 20348+), declared here (MinGW lacks its body).
MIDL_INTERFACE("F2CDD966-22AE-5EA1-9596-3A289344C3BE")
ProbeCaptureSession3 : public IInspectable {
public:
    virtual HRESULT STDMETHODCALLTYPE get_IsBorderRequired(boolean *value) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_IsBorderRequired(boolean value) = 0;
};
static const IID probe_iid_session3 = {0xF2CDD966, 0x22AE, 0x5EA1, {0x95, 0x96, 0x3A, 0x28, 0x93, 0x44, 0xC3, 0xBE}};

template <typename T> static void probe_release(T *&p) {
    if (p != nullptr) {
        p->Release();
        p = nullptr;
    }
}

static HRESULT probe_factory(const wchar_t *name, REFIID iid, void **out) {
    HSTRING string = nullptr;
    HRESULT made = WindowsCreateString(name, (UINT32)wcslen(name), &string);
    if (FAILED(made)) return made;
    HRESULT got = RoGetActivationFactory(string, iid, out);
    WindowsDeleteString(string);
    return got;
}

extern "C" int probe_wgc_run(void *window_handle, volatile LONG *stop, probe_wgc_frame_fn on_frame, void *context) {
    HWND window = (HWND)window_handle;
    HRESULT initialised = RoInitialize(RO_INIT_MULTITHREADED);
    if (FAILED(initialised) && initialised != RPC_E_CHANGED_MODE) {
        fprintf(stderr, "probe: wgc: RoInitialize failed 0x%08lx\n", (unsigned long)initialised);
        return -1;
    }
    int status = -1;
    ID3D11Device *device = nullptr;
    ID3D11DeviceContext *immediate = nullptr;
    IDXGIDevice *dxgi = nullptr;
    IInspectable *winrt_device_inspectable = nullptr;
    IDirect3DDevice *winrt_device = nullptr;
    IGraphicsCaptureItemInterop *item_interop = nullptr;
    IGraphicsCaptureItem *item = nullptr;
    IDirect3D11CaptureFramePoolStatics2 *pool_statics = nullptr;
    IDirect3D11CaptureFramePool *pool = nullptr;
    IGraphicsCaptureSession *session = nullptr;
    ID3D11Texture2D *staging = nullptr;
    SizeInt32 size = {0, 0}, pool_size = {0, 0};
    UINT staging_width = 0, staging_height = 0;
    HRESULT step = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr, D3D11_CREATE_DEVICE_BGRA_SUPPORT,
                                     nullptr, 0, D3D11_SDK_VERSION, &device, nullptr, &immediate);
    if (FAILED(step))
        step = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_WARP, nullptr, D3D11_CREATE_DEVICE_BGRA_SUPPORT, nullptr, 0,
                                 D3D11_SDK_VERSION, &device, nullptr, &immediate);
    const char *failed = "D3D11CreateDevice";
    if (SUCCEEDED(step)) { failed = "IDXGIDevice"; step = device->QueryInterface(__uuidof(IDXGIDevice), (void **)&dxgi); }
    if (SUCCEEDED(step)) { failed = "CreateDirect3D11DeviceFromDXGIDevice"; step = CreateDirect3D11DeviceFromDXGIDevice(dxgi, &winrt_device_inspectable); }
    if (SUCCEEDED(step)) { failed = "IDirect3DDevice"; step = winrt_device_inspectable->QueryInterface(__uuidof(IDirect3DDevice), (void **)&winrt_device); }
    if (SUCCEEDED(step)) { failed = "GraphicsCaptureItem factory"; step = probe_factory(L"Windows.Graphics.Capture.GraphicsCaptureItem", __uuidof(IGraphicsCaptureItemInterop), (void **)&item_interop); }
    if (SUCCEEDED(step)) { failed = "CreateForWindow"; step = item_interop->CreateForWindow(window, __uuidof(IGraphicsCaptureItem), (void **)&item); }
    if (SUCCEEDED(step)) { failed = "get_Size"; step = item->get_Size(&size); }
    if (SUCCEEDED(step)) { failed = "Direct3D11CaptureFramePool statics2"; step = probe_factory(L"Windows.Graphics.Capture.Direct3D11CaptureFramePool", __uuidof(IDirect3D11CaptureFramePoolStatics2), (void **)&pool_statics); }
    if (SUCCEEDED(step)) {
        failed = "CreateFreeThreaded";
        pool_size = size;
        step = pool_statics->CreateFreeThreaded(winrt_device, DirectX::DirectXPixelFormat_B8G8R8A8UIntNormalized, 2, pool_size, &pool);
    }
    if (SUCCEEDED(step)) { failed = "CreateCaptureSession"; step = pool->CreateCaptureSession(item, &session); }
    if (FAILED(step)) {
        fprintf(stderr, "probe: wgc: %s failed 0x%08lx; no Windows.Graphics.Capture source\n", failed, (unsigned long)step);
        goto done;
    }
    {
        IGraphicsCaptureSession2 *session2 = nullptr;
        if (SUCCEEDED(session->QueryInterface(__uuidof(IGraphicsCaptureSession2), (void **)&session2))) {
            session2->put_IsCursorCaptureEnabled(false);
            probe_release(session2);
        }
        ProbeCaptureSession3 *session3 = nullptr;
        HRESULT border = session->QueryInterface(probe_iid_session3, (void **)&session3);
        if (SUCCEEDED(border)) border = session3->put_IsBorderRequired(false);
        probe_release(session3);
        fprintf(stderr, "probe: wgc: capture border %s (0x%08lx)\n", SUCCEEDED(border) ? "off" : "left on",
                (unsigned long)border);
    }
    step = session->StartCapture();
    if (FAILED(step)) {
        fprintf(stderr, "probe: wgc: StartCapture failed 0x%08lx\n", (unsigned long)step);
        goto done;
    }
    fprintf(stderr, "probe: wgc: capturing the window, item %dx%d\n", (int)size.Width, (int)size.Height);
    status = 0;
    while (!*stop) {
        IDirect3D11CaptureFrame *frame = nullptr;
        if (FAILED(pool->TryGetNextFrame(&frame)) || frame == nullptr) {
            Sleep(0);
            continue;
        }
        ABI::Windows::Foundation::TimeSpan when = {0};
        SizeInt32 content = {0, 0};
        frame->get_SystemRelativeTime(&when);
        frame->get_ContentSize(&content);
        double qpc_ms = (double)when.Duration / 10000.0;
        IDirect3DSurface *surface = nullptr;
        ProbeDxgiInterfaceAccess *access = nullptr;
        ID3D11Texture2D *texture = nullptr;
        if (SUCCEEDED(frame->get_Surface(&surface)) &&
            SUCCEEDED(surface->QueryInterface(probe_iid_dxgi_access, (void **)&access)) &&
            SUCCEEDED(access->GetInterface(__uuidof(ID3D11Texture2D), (void **)&texture))) {
            D3D11_TEXTURE2D_DESC desc;
            texture->GetDesc(&desc);
            if (staging == nullptr || staging_width != desc.Width || staging_height != desc.Height) {
                probe_release(staging);
                D3D11_TEXTURE2D_DESC copy = desc;
                copy.Usage = D3D11_USAGE_STAGING;
                copy.BindFlags = 0;
                copy.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
                copy.MiscFlags = 0;
                if (SUCCEEDED(device->CreateTexture2D(&copy, nullptr, &staging))) {
                    staging_width = desc.Width;
                    staging_height = desc.Height;
                }
            }
            if (staging != nullptr) {
                immediate->CopyResource(staging, texture);
                D3D11_MAPPED_SUBRESOURCE mapped;
                if (SUCCEEDED(immediate->Map(staging, 0, D3D11_MAP_READ, 0, &mapped))) {
                    int width = content.Width < (INT32)desc.Width ? content.Width : (int)desc.Width;
                    int height = content.Height < (INT32)desc.Height ? content.Height : (int)desc.Height;
                    on_frame((const uint8_t *)mapped.pData, (int)mapped.RowPitch, width, height, qpc_ms, context);
                    immediate->Unmap(staging, 0);
                }
            }
        }
        probe_release(texture);
        probe_release(access);
        probe_release(surface);
        probe_release(frame);
        // The window's size changed: the pool follows, so later frames are not cut to the old size.
        if (content.Width != pool_size.Width || content.Height != pool_size.Height) {
            pool_size = content;
            if (pool_size.Width > 0 && pool_size.Height > 0)
                pool->Recreate(winrt_device, DirectX::DirectXPixelFormat_B8G8R8A8UIntNormalized, 2, pool_size);
        }
    }
done:
    if (session != nullptr) {
        ABI::Windows::Foundation::IClosable *closable = nullptr;
        if (SUCCEEDED(session->QueryInterface(__uuidof(ABI::Windows::Foundation::IClosable), (void **)&closable))) closable->Close();
        probe_release(closable);
    }
    probe_release(staging);
    probe_release(session);
    probe_release(pool);
    probe_release(pool_statics);
    probe_release(item);
    probe_release(item_interop);
    probe_release(winrt_device);
    probe_release(winrt_device_inspectable);
    probe_release(dxgi);
    probe_release(immediate);
    probe_release(device);
    return status;
}
