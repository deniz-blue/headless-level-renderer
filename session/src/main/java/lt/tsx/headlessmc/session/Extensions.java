package lt.tsx.headlessmc.session;

import java.util.List;
import java.util.ServiceLoader;
import lt.tsx.headlessmc.api.Extension;

public final class Extensions {
    private Extensions() {
    }

    public static List<Extension> discover() {
        Module module = Extensions.class.getModule();
        ServiceLoader<Extension> loader = module.isNamed() && module.getLayer() != null
            ? ServiceLoader.load(module.getLayer(), Extension.class)
            : ServiceLoader.load(Extension.class, Extensions.class.getClassLoader());
        return loader.stream().map(ServiceLoader.Provider::get).toList();
    }

    public static HandlerRegistry register(List<Extension> extensions) {
        HandlerRegistry registry = new HandlerRegistry();
        extensions.forEach(extension -> extension.register(registry));
        return registry;
    }
}
