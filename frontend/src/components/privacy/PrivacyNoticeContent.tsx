import type { ReactNode } from "react";
import { usePrivacyInfo } from "@/lib/privacy";
import { PrivacyContactSection } from "@/components/privacy/PrivacyContactSection";

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="flex flex-col gap-2">
      <h2 className="text-base font-semibold">{title}</h2>
      <div className="flex flex-col gap-2 text-sm leading-relaxed text-muted-foreground">
        {children}
      </div>
    </section>
  );
}

/**
 * Ang buong teksto ng Privacy Notice (RA 10173). Ginagamit sa /privacy page at sa PrivacySheet.
 *
 * Beta: the notice has not been reviewed by the university privacy officer.
 * Batch 16 (notice version 2026-12): idinagdag ang listahan mula sa coordinator, ang pansamantalang password,
 * ang pagkumpirma ng email at ang talaan ng account. Ang bagong bersyon ay ipapakita isang beses sa bawat student.
 * Batch 23: ang contact at retention ay galing sa Settings ng director (walang pangalan mula sa env, walang placeholder); ang pagbago
 * sa mga ito ay hindi nagpapalit ng bersyon.
 */
export function PrivacyNoticeContent() {
  const info = usePrivacyInfo();

  return (
    <div className="flex flex-col gap-6">
      <p className="text-sm leading-relaxed text-muted-foreground">
        Urdaneta City University uses this system to manage On-the-Job Training
        (OJT) and practicum. We follow the Data Privacy Act of 2012 (Republic
        Act No. 10173). This notice explains what we collect, why, and what you
        can do about it.
      </p>

      <Section title="What we collect">
        <p className="font-medium text-foreground">About students</p>
        <ul className="list-disc space-y-1 pl-5">
          <li>Profile: name, student number, email, contact number, address, birthday, sex at birth, year level, and parent or guardian details</li>
          <li>Course, program and the semester you are enrolled in</li>
          <li>Your host training establishment (company) and department</li>
          <li>Daily Time Records (DTR) and rendered hours</li>
          <li>Weekly reports</li>
          <li>Evaluations from your supervisor and coordinator</li>
          <li>Files you upload for requirements</li>
          {/* Batch 38: idinagdag nang hindi binabago ang notice version (ang privacy officer ang magpapasya) */}
          <li>A profile photo, if you choose to add one</li>
        </ul>
        {/* Batch 10: idinagdag nang hindi binabago ang notice version (hindi pinapa-acknowledge ulit ang dating student) */}
        <p>
          If you choose <span className="font-medium text-foreground">Continue with Google</span> or{" "}
          <span className="font-medium text-foreground">Sign in with Google</span>, Google sends us your name, your email
          address, and a Google account ID. We use them only to create your account and to sign you in. We don't receive
          your Google password, contacts, photos or any other Google data, and we don't post anything to your Google
          account.
        </p>
        <p>
          Your coordinator adds your account from the class list (your Student ID, name, course, subject code and,
          if given, your email and contact numbers). When you first sign in, you choose your own password, give or
          check your email, and may add your contact numbers.
        </p>
        <p>
          We keep a short history of your account: when it was added, set up, reset, disabled, enabled, archived or
          edited, and who did it. For actions you take yourself, we store a scrambled code made from your internet
          (IP) address, not the address itself, to help spot misuse.
        </p>
        <p className="font-medium text-foreground">About company supervisors</p>
        <ul className="list-disc space-y-1 pl-5">
          <li>Name, position, contact number and email</li>
        </ul>
      </Section>

      <Section title="Why we use it">
        <ul className="list-disc space-y-1 pl-5">
          <li>To place and monitor students during OJT and practicum</li>
          <li>To check requirements, DTRs and weekly reports</li>
          <li>To evaluate and grade students</li>
          <li>To prepare reports for the college and for CHED</li>
          <li>To contact supervisors about the students they supervise</li>
          <li>Your profile photo, if you add one, helps your coordinator recognise you. It is optional and is not used for grading.</li>
        </ul>
        <p>We do not sell your data or use it for advertising.</p>
      </Section>

      <Section title="Who can see it">
        <ul className="list-disc space-y-1 pl-5">
          <li>You (the student) can see your own records</li>
          <li>Your OJT coordinator</li>
          <li>Your program head</li>
          <li>System administrators, only when needed to run the system</li>
        </ul>
        <p>
          Your profile photo is seen only by you and your coordinator. It is not shown to companies or supervisors, not
          printed on reports or exports, and not shared outside the university.
        </p>
        <p>
          Companies and supervisors do not have accounts in this system. We
          share information outside the university only when the law requires
          it, such as reports to CHED.
        </p>
      </Section>

      <Section title="How long we keep it">
        <p>
          We keep your records for{" "}
          <span className="font-medium text-foreground">{info.retention}</span>.
          After that, we delete or anonymize them, unless the law requires us
          to keep them longer.
        </p>
        <p>
          Your profile photo is kept until you remove or replace it, or until the semester's records are deleted. A
          removed or replaced photo is deleted from storage right away.
        </p>
      </Section>

      <Section title="How we protect it">
        <ul className="list-disc space-y-1 pl-5">
          <li>Access needs a login, and each role sees only what it needs</li>
          <li>Passwords are stored hashed, never as plain text</li>
          <li>
            Your first password is temporary. It works only to set up your account, stops working once you choose your
            own, and expires after 30 days. Your coordinator can reset it but can never see your own password.
          </li>
          <li>
            Password reset links are sent only to an email you have confirmed. Sign in with Google works only with a
            confirmed email.
          </li>
          <li>Connections to the system use HTTPS</li>
          <li>Uploaded requirement files open only through private, time-limited links</li>
          <li>
            Your profile photo is resized and its location and camera details are removed before it is stored. It opens
            only through your login, never through a public link.
          </li>
          <li>If you sign in with Google, we keep only your Google account ID to recognise your account. We don't keep any Google sign-in tokens.</li>
        </ul>
      </Section>

      <Section title="Your rights">
        <p>Under the Data Privacy Act, you have the right to:</p>
        <ul className="list-disc space-y-1 pl-5">
          <li>Be informed about how your data is used</li>
          <li>Access your data and get a copy</li>
          <li>Correct data that is wrong or incomplete</li>
          <li>Object to processing, where allowed</li>
          <li>Ask us to delete or block your data, where allowed by law and school rules</li>
          <li>Remove your profile photo at any time from your Profile</li>
          <li>
            File a complaint with the National Privacy Commission (
            <a
              className="underline underline-offset-2 hover:text-foreground"
              href="https://privacy.gov.ph"
              target="_blank"
              rel="noreferrer"
            >
              privacy.gov.ph
            </a>
            )
          </li>
        </ul>
      </Section>

      <PrivacyContactSection contact={info.contact} />

      {info.version && (
        <p className="text-xs text-muted-foreground">Notice version {info.version}</p>
      )}
    </div>
  );
}
