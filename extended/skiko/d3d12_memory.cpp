// The graphics memory Skia draws with on Windows, taken in small blocks.
//
// Skia makes its own allocator for a Direct3D 12 device when it is given none, and leaves the
// size of a block to the library under it: 256 MB, of which the first block is an eighth. So a
// window that draws one button holds 32 MB. For Vulkan Skia sets 4 MB on the same kind of
// allocator ("a good compromise of not wasting unused allocated space and not making too many
// small allocations"); this is that size for Direct3D. The first block is then 512 KB, the
// blocks after it grow to 4 MB, and a picture larger than half a block has memory of its own.
//
// Everything else is as Skia's own allocator does it (GrD3DAMDMemoryAllocator), which its
// distribution has compiled but ships no header for.
#include "ganesh/d3d/GrD3DBackendContext.h"

#include "D3D12MemAlloc.h"

namespace {

constexpr UINT64 kBlockSize = 4 * 1024 * 1024;

class Allocation final : public GrD3DAlloc {
public:
    explicit Allocation(D3D12MA::Allocation* allocation) : fAllocation(allocation) {}
    ~Allocation() override { fAllocation->Release(); }

    D3D12MA::Allocation* const fAllocation;
};

class SmallBlocks final : public GrD3DMemoryAllocator {
public:
    explicit SmallBlocks(D3D12MA::Allocator* allocator) : fAllocator(allocator) {}
    ~SmallBlocks() override { fAllocator->Release(); }

    gr_cp<ID3D12Resource> createResource(D3D12_HEAP_TYPE heapType,
                                         const D3D12_RESOURCE_DESC* resourceDesc,
                                         D3D12_RESOURCE_STATES initialResourceState,
                                         sk_sp<GrD3DAlloc>* allocation,
                                         const D3D12_CLEAR_VALUE* clearValue) override {
        D3D12MA::ALLOCATION_DESC allocationDesc = {};
        allocationDesc.HeapType = heapType;
        gr_cp<ID3D12Resource> resource;
        D3D12MA::Allocation* made = nullptr;
        if (FAILED(fAllocator->CreateResource(&allocationDesc, resourceDesc, initialResourceState,
                                              clearValue, &made, IID_PPV_ARGS(&resource)))) {
            return nullptr;
        }
        allocation->reset(new Allocation(made));
        return resource;
    }

    gr_cp<ID3D12Resource> createAliasingResource(sk_sp<GrD3DAlloc>& allocation,
                                                 uint64_t localOffset,
                                                 const D3D12_RESOURCE_DESC* resourceDesc,
                                                 D3D12_RESOURCE_STATES initialResourceState,
                                                 const D3D12_CLEAR_VALUE* clearValue) override {
        gr_cp<ID3D12Resource> resource;
        if (FAILED(fAllocator->CreateAliasingResource(
                    static_cast<Allocation*>(allocation.get())->fAllocation, localOffset, resourceDesc,
                    initialResourceState, clearValue, IID_PPV_ARGS(&resource)))) {
            return nullptr;
        }
        return resource;
    }

private:
    D3D12MA::Allocator* const fAllocator;
};

}  // namespace

// Null where the device refuses it, and Skia then makes its own.
sk_sp<GrD3DMemoryAllocator> skikoSmallBlocks(IDXGIAdapter* adapter, ID3D12Device* device) {
    D3D12MA::ALLOCATOR_DESC desc = {};
    desc.pAdapter = adapter;
    desc.pDevice = device;
    desc.PreferredBlockSize = kBlockSize;
    // One context draws from one thread, which is what Skia asks for as well.
    desc.Flags = D3D12MA::ALLOCATOR_FLAG_SINGLETHREADED;
    D3D12MA::Allocator* allocator = nullptr;
    if (FAILED(D3D12MA::CreateAllocator(&desc, &allocator))) return nullptr;
    return sk_sp<GrD3DMemoryAllocator>(new SmallBlocks(allocator));
}
