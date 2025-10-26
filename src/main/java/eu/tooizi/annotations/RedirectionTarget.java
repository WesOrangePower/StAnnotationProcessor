package eu.tooizi.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field as the redirection target for generated getters and setters in the enclosing class.
 * <p>
 * Exactly one field per class must carry this annotation, and that field's declared type must be the same as
 * the enclosing class. The annotation processor will then generate methods for fields annotated with
 * {@link RedirectGetter} and {@link RedirectSetter} so that reads and writes occur on this target instance
 * instead of on {@code this} object.
 *
 * <h3>Semantics</h3>
 * <ul>
 *   <li>For {@link RedirectSetter}: {@code setX(v)} assigns {@code this.<target>.x = v}.</li>
 *   <li>For {@link RedirectGetter}: {@code getX()} (or {@code isX()} for booleans) returns
 *       {@code this.<target>.x}. If {@link RedirectGetter#coalesce()} is true and the field is non-primitive,
 *       the generated code falls back to {@code this.x} when the target's value is {@code null}.</li>
 * </ul>
 *
 * <h3>Constraints</h3>
 * <ul>
 *   <li>There must be exactly one {@code @RedirectionTarget} in the class; multiple targets cause a
 *       compilation error.</li>
 *   <li>The target field's declared type must equal the enclosing class type; otherwise, compilation fails.</li>
 *   <li>Using {@code @RedirectGetter} or {@code @RedirectSetter} in a class without a {@code @RedirectionTarget}
 *       causes a compilation error.</li>
 * </ul>
 *
 * <h3>Example</h3>
 * <pre>{@code
 * class MessageData {
 *   @RedirectGetter(coalesce = true)
 *   @RedirectSetter
 *   private String name;
 *
 *   @RedirectionTarget
 *   private MessageData inner;
 * }
 * }</pre>
 *
 * Generates (simplified):
 * <pre>{@code
 * public void setName(String name) {
 *   this.inner.name = name;
 * }
 *
 * public String getName() {
 *   String s = this.inner.name;
 *   if (s == null) s = this.name;
 *   return s;
 * }
 * }</pre>
 *
 * @implSpec This annotation has {@linkplain java.lang.annotation.RetentionPolicy#SOURCE source} retention and is
 *           consumed during compilation by {@code RedirectCoalesceAnnotationProcessor}. No runtime behavior is added.
 * @apiNote The target instance may be {@code null} at runtime; generated accessors will throw
 *          {@link NullPointerException} on direct access. With coalescing getters, the behavior is equivalent to
 *          reading from {@code this} when the target or the target's value is {@code null}.
 * @see RedirectGetter
 * @see RedirectSetter
 */
@Documented
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.FIELD)
public @interface RedirectionTarget {

}
