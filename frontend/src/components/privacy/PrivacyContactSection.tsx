import type { PrivacyContact } from "@/lib/privacy";
import { telHref } from "@/lib/privacyContact";

/** Pamagat ng bahagi ng notice (Batch 23: kapalit ng lumang bahagi na may pangalan mula sa env) */
export const PRIVACY_CONTACT_TITLE = "Questions or requests about your data";

/**
 * Batch 23: "Questions or requests about your data". Ginagamit ng Privacy Notice at ng preview sa Settings ng
 * director, kaya pareho ang nakikita. Ang mga linyang walang laman ay hindi ipinapakita; walang contact =
 * "please contact your coordinator" (walang kahon, walang placeholder).
 */
export function PrivacyContactSection({ contact }: { contact: PrivacyContact | null }) {
  return (
    <section className="flex flex-col gap-2">
      <h2 className="text-base font-semibold">{PRIVACY_CONTACT_TITLE}</h2>
      <div className="flex flex-col gap-2 text-sm leading-relaxed text-muted-foreground">
        {contact ? (
          <>
            <p>For questions or requests about your data, contact:</p>
            <div className="rounded-lg border bg-muted/40 px-4 py-3 text-foreground">
              {contact.name && <p className="font-medium break-words">{contact.name}</p>}
              {contact.position && <p className="text-sm break-words">{contact.position}</p>}
              <p className="text-sm break-all">
                <a className="text-primary underline underline-offset-2" href={`mailto:${contact.email}`}>
                  {contact.email}
                </a>
              </p>
              {contact.phone && (
                <p className="text-sm">
                  <a className="underline underline-offset-2" href={telHref(contact.phone)}>
                    {contact.phone}
                  </a>
                </p>
              )}
            </div>
          </>
        ) : (
          <p>For questions or requests about your data, please contact your coordinator.</p>
        )}
      </div>
    </section>
  );
}
