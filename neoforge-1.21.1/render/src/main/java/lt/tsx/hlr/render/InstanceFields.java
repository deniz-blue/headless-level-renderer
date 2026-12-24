package lt.tsx.hlr.render;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

record InstanceFields(List<Field> fields) {
    static InstanceFields declaredBy(Class<?>... types) {
        return new InstanceFields(
            Stream.of(types)
                .flatMap(type -> Arrays.stream(type.getDeclaredFields()))
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .peek(field -> field.setAccessible(true))
                .toList()
        );
    }

    void copy(Object from, Object into) {
        for (Field field : fields) {
            try {
                field.set(into, field.get(from));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("could not copy " + field + " of " + from, e);
            }
        }
    }
}
