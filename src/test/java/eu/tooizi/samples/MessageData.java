package eu.tooizi.samples;

import eu.tooizi.annotations.RedirectGetter;
import eu.tooizi.annotations.RedirectSetter;
import eu.tooizi.annotations.RedirectionTarget;

@SuppressWarnings("ALL")
public class MessageData {
  @RedirectGetter(coalesce = true)
  @RedirectSetter
  private String name;

  @RedirectGetter
  private Boolean read;

  @RedirectionTarget
  private MessageData inner;

  public void setInner(MessageData inner) {
    this.inner = inner;
  }
}
