package eu.tooizi.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares that a redirecting setter method should be generated for the annotated field.
 * <p>
 * The generated method will be named {@code setX} (where {@code X} is the capitalized field name)
 * and will assign the given value to the corresponding field on the class' {@link RedirectionTarget}
 * rather than to the field on {@code this}. In other words, inside the generated setter the assignment is:
 * <pre>{@code
 * this.<redirectionTarget>.<field> = value;
 * }</pre>
 *
 * Requirements and constraints:
 * <ul>
 *   <li>Exactly one field in the enclosing class must be annotated with {@link RedirectionTarget}.</li>
 *   <li>The {@link RedirectionTarget}-annotated field's declared type must be the same as the enclosing class.</li>
 *   <li>If no {@link RedirectionTarget} is present, or more than one is present, compilation fails with an error.</li>
 *   <li>The redirection target must be non-null at runtime; otherwise, the generated setter will throw a {@link NullPointerException}.</li>
 * </ul>
 *
 * <h3>Example</h3>
 * <pre>{@code
 * class MessageData {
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
 * }</pre>
 *
 * @apiNote This annotation is processed at compile time; no runtime retention is needed. The
 *          generated method is injected into the same class that declares the annotated field.
 * @see RedirectGetter
 * @see RedirectionTarget
 */
@Documented
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.FIELD)
public @interface RedirectSetter {
}
