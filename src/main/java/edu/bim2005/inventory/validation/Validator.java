package edu.bim2005.inventory.validation;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflection-based validator that enforces {@link NotBlank} and {@link Range}
 * annotations on Java records and regular classes at runtime.
 */
public final class Validator {

    private Validator() {
    }

    public static void validate(Object target) {
        if (target == null) {
            throw new ValidationException("Object to validate must not be null.");
        }

        List<String> errors = new ArrayList<>();
        Class<?> type = target.getClass();

        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                try {
                    Object value = component.getAccessor().invoke(target);
                    checkAnnotations(component.getName(), value,
                            component.getAnnotation(NotBlank.class),
                            component.getAnnotation(Range.class),
                            errors);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new ValidationException("Could not validate component: " + component.getName());
                }
            }
        } else {
            for (Field field : type.getDeclaredFields()) {
                field.setAccessible(true);
                try {
                    Object value = field.get(target);
                    checkAnnotations(field.getName(), value,
                            field.getAnnotation(NotBlank.class),
                            field.getAnnotation(Range.class),
                            errors);
                } catch (IllegalAccessException e) {
                    throw new ValidationException("Could not validate field: " + field.getName());
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new ValidationException(String.join("; ", errors));
        }
    }

    private static void checkAnnotations(String name,
                                         Object value,
                                         NotBlank notBlank,
                                         Range range,
                                         List<String> errors) {
        if (notBlank != null) {
            if (!(value instanceof String str) || str.isBlank()) {
                errors.add(name + " " + notBlank.message());
            }
        }

        if (range != null && value instanceof Number num) {
            double v = num.doubleValue();
            if (Double.isNaN(v) || v < range.min() || v > range.max()) {
                errors.add(String.format("%s %s (got %.2f, expected %.2f..%.2f)",
                        name, range.message(), v, range.min(), range.max()));
            }
        }
    }
}
