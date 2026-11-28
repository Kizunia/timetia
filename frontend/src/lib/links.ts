/**
 * Whether the text is an absolute http or https address with a host, the only kind of meeting link the server stores and the
 * only kind the interface makes clickable: a `javascript:` or `data:` link must never become an anchor. The server's check
 * is authoritative; this one is for the form and for links stored before the server had it.
 */
export function isWebLink(value: string): boolean {
  if (!/^https?:\/\/[^/?#\s]/i.test(value) || /\s/.test(value)) return false;
  try {
    return new URL(value).hostname !== "";
  } catch {
    return false;
  }
}
