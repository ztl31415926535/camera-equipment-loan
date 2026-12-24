package cn.edu.camera.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CheckoutDraftStoreTest {
    private final CheckoutDraftStore store = new CheckoutDraftStore();

    @Test
    void draftsAreKeyedByKindReservationIdAndPurpose() {
        store.save(CheckoutDraftStore.Kind.REVIEW, 391, "校园宣传片拍摄", "先核对时段");
        store.save(CheckoutDraftStore.Kind.REVIEW, 391, "社团活动", "另一条用途的草稿");
        store.save(CheckoutDraftStore.Kind.REVIEW, 392, "校园宣传片拍摄", "另一条预约");
        store.save(CheckoutDraftStore.Kind.RETURN, 391, "校园宣传片拍摄", "电池与存储卡齐全");

        assertEquals("先核对时段", store.draft(CheckoutDraftStore.Kind.REVIEW, 391, "校园宣传片拍摄"));
        assertEquals("另一条用途的草稿", store.draft(CheckoutDraftStore.Kind.REVIEW, 391, "社团活动"));
        assertEquals("另一条预约", store.draft(CheckoutDraftStore.Kind.REVIEW, 392, "校园宣传片拍摄"));
        assertEquals("电池与存储卡齐全", store.draft(CheckoutDraftStore.Kind.RETURN, 391, "校园宣传片拍摄"));
        assertEquals("", store.draft(CheckoutDraftStore.Kind.RETURN, 392, "校园宣传片拍摄"));
        assertEquals(4, store.size());
    }

    @Test
    void purposeNullAndEmptyShareTheSameDraftAndSavingOverwritesLiveText() {
        store.save(CheckoutDraftStore.Kind.RETURN, 7, null, "初稿");
        assertEquals("初稿", store.draft(CheckoutDraftStore.Kind.RETURN, 7, ""));
        store.save(CheckoutDraftStore.Kind.RETURN, 7, "", "实时修改后的草稿");
        assertEquals("实时修改后的草稿", store.draft(CheckoutDraftStore.Kind.RETURN, 7, null));
        assertEquals(1, store.size());
    }

    @Test
    void onlyTheSuccessfulOperationsDraftIsCleared() {
        store.save(CheckoutDraftStore.Kind.REVIEW, 391, "拍摄", "审批草稿");
        store.save(CheckoutDraftStore.Kind.RETURN, 391, "拍摄", "归还草稿");
        store.save(CheckoutDraftStore.Kind.REVIEW, 392, "拍摄", "保留的草稿");

        store.clear(CheckoutDraftStore.Kind.REVIEW, 391, "拍摄");

        assertEquals("", store.draft(CheckoutDraftStore.Kind.REVIEW, 391, "拍摄"));
        assertEquals("归还草稿", store.draft(CheckoutDraftStore.Kind.RETURN, 391, "拍摄"));
        assertEquals("保留的草稿", store.draft(CheckoutDraftStore.Kind.REVIEW, 392, "拍摄"));
        assertEquals(2, store.size());
    }
}
