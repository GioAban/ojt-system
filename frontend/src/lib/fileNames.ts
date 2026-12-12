// Pangalan ng file na in-upload ng student, para sa mga screen ng coordinator.
//
// Ang orihinal na pangalan ay naka-save sa submission_files.name noong i-upload (nilinis: walang folder,
// ang ibang titik ay "_", hanggang 120). Sa mga lumang row (path lang), ang dulo ng path ang dumarating,
// na maaaring may "UUID-" sa harap o UUID lang. Hindi kailanman ipinapakita ang storage key o UUID bilang pangalan.

/** Kapag walang makitang pangalan (lumang upload) */
export const NO_FILE_NAME = "Uploaded file";

const UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
const UUID_PREFIX = new RegExp(`^${UUID}-`, "i");
const UUID_ONLY = new RegExp(`^${UUID}(\\.[a-z0-9]{1,10})?$`, "i");

/**
 * Ang pangalang ipapakita, o null kapag wala (blangko, UUID lang, o storage key).
 * Hindi nito binabago ang pangalang ginagamit sa Download.
 */
export function uploadedFileName(raw: string | null | undefined): string | null {
  if (typeof raw !== "string") return null;
  let name = raw.trim();
  if (!name) return null;
  // Dulo lang ng path (kung path o storage key ang dumating)
  name = name.slice(Math.max(name.lastIndexOf("/"), name.lastIndexOf("\\")) + 1);
  name = name.replace(UUID_PREFIX, "").trim();
  if (!name || UUID_ONLY.test(name)) return null;
  return name;
}

/** Para sa label: ang pangalan, o "Uploaded file" kapag wala */
export const shownFileName = (raw: string | null | undefined): string => uploadedFileName(raw) ?? NO_FILE_NAME;
