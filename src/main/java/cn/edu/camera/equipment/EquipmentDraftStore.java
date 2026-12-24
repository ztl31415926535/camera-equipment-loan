package cn.edu.camera.equipment;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 器材新增/编辑草稿的内存暂存区。按器材主键保存（新增使用 {@link #NEW_KEY}），
 * 只在本次程序运行期间有效；保存成功或删除后由控制器清理。
 */
final class EquipmentDraftStore {

    /** 新增器材还没有主键，统一使用 0 作为草稿键。 */
    static final long NEW_KEY = 0L;

    private static final Map<Long, Draft> DRAFTS = new LinkedHashMap<>();

    private EquipmentDraftStore() {
    }

    static synchronized void put(long entityId, Draft draft) {
        if (draft != null) {
            DRAFTS.put(entityId, draft);
        }
    }

    static synchronized Optional<Draft> get(long entityId) {
        return Optional.ofNullable(DRAFTS.get(entityId));
    }

    static synchronized void remove(long entityId) {
        DRAFTS.remove(entityId);
    }

    static synchronized void clear() {
        DRAFTS.clear();
    }

    static synchronized int size() {
        return DRAFTS.size();
    }

    /** 表单快照：当前基础字段和各类别本轮输入的技术参数，便于切类别及重新打开时恢复。 */
    record Draft(EquipmentEditorDialog.EquipmentFormData data,
                 Map<String, Map<String, String>> specsByCategory) {
        Draft {
            if (data == null) {
                throw new IllegalArgumentException("草稿内容不能为空。");
            }
            Map<String, Map<String, String>> copied = new LinkedHashMap<>();
            if (specsByCategory != null) {
                specsByCategory.forEach((category, values) -> {
                    Map<String, String> copy = new LinkedHashMap<>();
                    if (values != null) {
                        values.forEach((key, value) -> copy.put(key, value == null ? "" : value));
                    }
                    copied.put(category, java.util.Collections.unmodifiableMap(copy));
                });
            }
            specsByCategory = java.util.Collections.unmodifiableMap(copied);
        }
    }
}
