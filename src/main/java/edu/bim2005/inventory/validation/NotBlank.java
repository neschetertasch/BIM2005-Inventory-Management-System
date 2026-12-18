package edu.bim2005.inventory.validation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a String field or record component as required and non-blank.
 * Checked at runtime via reflection by {@link Validator}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
public @interface NotBlank {
    String message() default "must not be blank";
}
