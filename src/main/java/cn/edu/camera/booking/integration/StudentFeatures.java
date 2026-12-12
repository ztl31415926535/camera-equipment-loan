package cn.edu.camera.booking.integration;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.function.Consumer;
import javafx.scene.layout.VBox;

/** Only installed features are shown; never presents mock stats as live data. */
public final class StudentFeatures implements AutoCloseable {
    private final Map<StudentFeatureProvider.Kind, StudentFeatureProvider> providers =
            new EnumMap<>(StudentFeatureProvider.Kind.class);
    private final Map<StudentFeatureProvider.Kind, StudentFeatureProvider.Feature> mounted =
            new EnumMap<>(StudentFeatureProvider.Kind.class);
    private final Consumer<String> warning;

    public StudentFeatures(Iterable<StudentFeatureProvider> source, Consumer<String> warning) {
        this.warning = warning;
        for (var provider : source) {
            if (providers.putIfAbsent(provider.kind(), provider) != null)
                throw new IllegalStateException("同一学生组件不能注册两次：" + provider.kind());
        }
    }

    public static StudentFeatures discover(Consumer<String> warning) {
        return new StudentFeatures(ServiceLoader.load(StudentFeatureProvider.class), warning);
    }

    public Optional<StudentFeatureProvider.Feature> create(StudentFeatureProvider.Kind kind,
                                                           StudentFeatureProvider.Context context) {
        var provider = providers.get(kind);
        if (provider == null) return Optional.empty();
        return Optional.of(provider.create(context));
    }

    public void mount(StudentFeatureProvider.Kind kind, VBox slot, StudentFeatureProvider.Context context) {
        try {
            create(kind, context).ifPresent(feature -> {
                mounted.put(kind, feature);
                slot.getChildren().setAll(feature.view());
                slot.setVisible(true);
                slot.setManaged(true);
            });
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            warning.accept("部分辅助功能暂时无法加载，仍可正常查询和预约器材。");
        }
    }

    public void reset() { mounted.values().forEach(StudentFeatureProvider.Feature::reset); }
    @Override public void close() {
        mounted.values().forEach(feature -> {
            try { feature.close(); } catch (RuntimeException ex) { ex.printStackTrace(); }
        });
        mounted.clear();
    }
}
