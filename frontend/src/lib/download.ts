import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";

/** Pangalan ng file mula sa Content-Disposition; fallback kapag wala */
function filenameOf(header: string | undefined, fallback: string) {
  if (!header) return fallback;
  const star = /filename\*=UTF-8''([^;]+)/i.exec(header);
  if (star) return decodeURIComponent(star[1]);
  const plain = /filename="?([^";]+)"?/i.exec(header);
  return plain ? plain[1] : fallback;
}

/**
 * Dina-download ang file na nasa likod ng login (Excel, ZIP). Ang blob ay hindi sine-save sa offline cache
 * (readCache ay JSON lang). Nagbabato ng Error na may mensaheng mababasa ng tao kapag pumalya.
 */
export async function downloadFile(path: string, params: Record<string, unknown>, fallbackName: string) {
  return save(() => api.get<Blob>(path, { params, responseType: "blob", timeout: 5 * 60_000 }), fallbackName);
}

/** Batch 18: gaya ng downloadFile pero POST (hal. ang listahan ng mga id sa export ng Students list) */
export async function downloadPost(path: string, body: unknown, fallbackName: string) {
  return save(() => api.post<Blob>(path, body, { responseType: "blob", timeout: 5 * 60_000 }), fallbackName);
}

async function save(request: () => Promise<{ data: Blob; headers: Record<string, unknown> }>, fallbackName: string) {
  try {
    const res = await request();
    const name = filenameOf(res.headers["content-disposition"] as string | undefined, fallbackName);
    const url = URL.createObjectURL(res.data);
    const link = document.createElement("a");
    link.href = url;
    link.download = name;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  } catch (err) {
    // Ang error ng blob request ay blob din: basahin bilang text
    const data = (err as { response?: { data?: unknown } })?.response?.data;
    if (data instanceof Blob) {
      const text = (await data.text().catch(() => "")).trim();
      if (text && text.length < 300 && !text.startsWith("<")) throw new Error(text, { cause: err });
    }
    throw new Error(getErrorMessage(err, "Couldn't download the file. Please try again."), { cause: err });
  }
}
