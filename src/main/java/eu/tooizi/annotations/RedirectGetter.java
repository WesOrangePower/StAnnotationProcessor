package eu.tooizi.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares that a redirecting getter method should be generated for the annotated field.
 * <p>
 * The generated method will be named {@code getX} for most types (where {@code X} is the capitalized
 * field name). For {@code boolean} or {@link Boolean} fields, the method will be named {@code isX}.
 * The method reads from the {@link RedirectionTarget target}'s field instead of {@code this} instance.
 *
 * <h3>Coalesce behavior</h3>
 * When {@link #coalesce()} is set to {@code true} and the field type is non-primitive, the generated getter
 * implements a null-coalescing fallback: it first reads {@code this.<target>.<field>}; if that value is {@code null},
 * it returns {@code this.<field>} instead. This allows the target to override values while still falling back to the
 * enclosing instance when the target does not provide one.
 *
 * <h3>Requirements and constraints</h3>
 * <ul>
 *   <li>Exactly one field in the enclosing class must be annotated with {@link RedirectionTarget}.</li>
 *   <li>The {@link RedirectionTarget}-annotated field's declared type must be the same as the enclosing class.</li>
 *   <li>Using {@code @RedirectGetter} without a {@code @RedirectionTarget} in the same class causes a compilation error.</li>
 *   <li>For primitive fields, {@link #coalesce()} has no effect (primitives cannot be {@code null}).</li>
 *   <li>The redirection target must be non-null at runtime to access its field; otherwise, the generated getter
 *       may throw a {@link NullPointerException}. If coalescing is enabled and the target is null, the behavior
 *       is equivalent to reading the field from {@code this}.</li>
 * </ul>
 *
 * <h3>Example</h3>
 * <pre>{@code
 * class MessageData {
 *   @RedirectGetter(coalesce = true)
 *   private String name;
 *
 *   @RedirectGetter
 *   private Boolean read;
 *
 *   @RedirectionTarget
 *   private MessageData inner;
 * }
 * }</pre>
 *
 * Generates (simplified):
 * <pre>{@code
 * public String getName() {
 *   String s = this.inner.name;
 *   if (s == null) s = this.name;
 *   return s;
 * }
 *
 * public Boolean isRead() {
 *   return this.inner.read;
 * }
 * }</pre>
 *
 * @apiNote This annotation is processed at compile time; methods are injected into the same class.
 * @see RedirectSetter
 * @see RedirectionTarget
 */
@Documented
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.FIELD)
public @interface RedirectGetter {
  /**
   * Enables null-coalescing fallback for non-primitive types: read from the target first, then from this instance
   * if the target's value is {@code null}.
   */
  boolean coalesce() default false;
}
