/**
 * Mga browser sa loob ng app (Messenger, Facebook, Instagram, LINE, WeChat, TikTok, Android WebView). Hinaharang
 * ng Google ang sign-in dito ("disallowed_useragent"), kaya itinatago ang Google button at may paalala na buksan
 * sa Chrome o Safari. Puwede pa ring gamitin ang karaniwang form.
 */
const IN_APP = /FBAN|FBAV|FB_IAB|FBIOS|FB4A|Messenger|Instagram|\bLine\/|MicroMessenger|musical_ly|TikTok|BytedanceWebview|Snapchat|; wv\)/i;

export function isInAppBrowser(ua: string = typeof navigator === "undefined" ? "" : navigator.userAgent): boolean {
  return IN_APP.test(ua);
}

export function isAndroid(ua: string = typeof navigator === "undefined" ? "" : navigator.userAgent): boolean {
  return /Android/i.test(ua);
}

/** Link na nagbubukas ng parehong page sa Chrome (Android lang); null kapag hindi https/http */
export function chromeIntentUrl(href: string = window.location.href): string | null {
  try {
    const u = new URL(href);
    if (u.protocol !== "https:" && u.protocol !== "http:") return null;
    const scheme = u.protocol.replace(":", "");
    return `intent://${u.host}${u.pathname}${u.search}${u.hash}#Intent;scheme=${scheme};package=com.android.chrome;end`;
  } catch {
    return null;
  }
}

/** Kinokopya ang link; true = nakopya. May lumang paraan para sa mga in-app browser na walang clipboard API */
export async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // susubukan ang lumang paraan
  }
  try {
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}
