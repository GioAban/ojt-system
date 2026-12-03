import { useCallback, useEffect, useRef, useState } from "react";
import { Check, ChevronLeft, ChevronRight, Eye, Inbox, Link2, MailCheck, MailWarning, RotateCw, Search, ShieldOff, X } from "lucide-react";
import { Link } from "react-router-dom";
import api from "@/lib/api";
import { StudentSummarySheet } from "@/components/students/StudentSummarySheet";
import { LinkCompareSheet } from "@/components/students/LinkCompareSheet";
import { useOnRefresh } from "@/lib/refresh";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { GENDERS, YEARS, required, validEmail, validNumber } from "@/lib/students";
import { cn } from "@/lib/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import type { EnrollmentLinkState, RegistrationStatus } from "@/types/students";
import type {
  BulkItemsResult,
  ManualVerifyResult,
  RegistrationGroup,
  RegistrationPage,
  RegistrationPageRow,
} from "@/types/registrations";
import { EnrollmentLinkCard } from "@/components/students/EnrollmentLinkCard";
import { BulkResultDialog } from "@/components/students/BulkResultDialog";
import { EditableCell } from "@/components/tracking/EditableCell";
import { SelectCell } from "@/components/students/SelectCell";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

const LINK = "/coordinator/student-management/enrollment";
const REG = "/coordinator/student-management/registrations";
const PAGE_SIZES = [10, 25, 50] as const;
const SIZE_KEY = "registrations_page_size";

type Row = RegistrationPageRow;
type EditField = "studentNumber" | "lastname" | "firstname" | "middleInitial" | "year" | "gender" | "course" | "email";

/** Ang "Awaiting email" ay "Awaiting verification" kapag mano-mano ang pag-verify ng coordinator */
const FILTERS: { key: RegistrationGroup; label: string; manualLabel?: string }[] = [
  { key: "APPROVAL", label: "Needs approval" },
  { key: "EMAIL", label: "Awaiting email", manualLabel: "Awaiting verification" },
  { key: "CREATED", label: "Accounts created" },
  { key: "CLOSED", label: "Rejected / revoked" },
];

const BADGE: Record<RegistrationStatus, { label: string; className: string }> = {
  EMAIL_PENDING: { label: "Awaiting email", className: "bg-sky-100 text-sky-800 dark:bg-sky-950 dark:text-sky-300" },
  PENDING: { label: "Awaiting my approval", className: "bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300" },
  VERIFIED: { label: "Account created", className: "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300" },
  REJECTED: { label: "Rejected", className: "bg-muted text-muted-foreground" },
  REVOKED: { label: "Revoked", className: "bg-destructive/10 text-destructive" },
};

const EMPTY_COUNTS: Record<RegistrationGroup, number> = { EMAIL: 0, APPROVAL: 0, CREATED: 0, CLOSED: 0 };

interface Props {
  semesterId: number;
  visible: boolean;
  onPendingChange: (count: number) => void;
  /** May nagbago sa mga account (approve, verify o revoke): i-refresh ang Students list */
  onVerified: () => void;
}

function displayName(r: Pick<Row, "lastname" | "firstname" | "middleInitial">) {
  return `${r.lastname}, ${r.firstname}${r.middleInitial ? ` ${r.middleInitial}.` : ""}`;
}

function when(iso: string | null | undefined) {
  if (!iso) return "";
  const d = new Date(iso);
  return Number.isNaN(d.getTime())
    ? ""
    : d.toLocaleString(undefined, { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" });
}

/** ju•••@gmail.com: sapat para makilala, hindi buong address sa dialog */
function maskEmail(email: string) {
  const at = email.indexOf("@");
  if (at <= 0) return "•••";
  return `${email.slice(0, Math.min(2, at))}•••${email.slice(at)}`;
}

function validInitial(v: string) {
  return !v.trim() || /^[A-Za-zÑñ]\.?$/.test(v.trim()) ? null : "One letter only.";
}

function loadSize(): number {
  try {
    const v = Number(localStorage.getItem(SIZE_KEY));
    return (PAGE_SIZES as readonly number[]).includes(v) ? v : 25;
  } catch {
    return 25;
  }
}

function saveSize(v: number) {
  try {
    localStorage.setItem(SIZE_KEY, String(v));
  } catch {
    // walang storage (private mode): sa session na ito lang
  }
}

/** Kailangan bang ipakita ang resulta sa dialog (may hindi nagawa o may tala), o sapat na ang toast */
function needsResultDialog(data: BulkItemsResult) {
  return data.skipped > 0 || data.results.some((r) => r.ok && (r.reason || r.emailSent === false));
}

const editable = (r: Row) => r.status === "EMAIL_PENDING" || r.status === "PENDING";

type Closing = { kind: "reject" | "revoke"; row: Row } | { kind: "bulk-reject"; ids: number[] };
type Verifying = { kind: "one"; row: Row } | { kind: "bulk"; ids: number[] };

/**
 * Lahat ng nag-register sa link: ayusin, resend, mano-manong verify ng email (isa o marami),
 * approve (isa o marami), reject (isa o marami), at revoke. Isang pahina lang ang kinukuha (server-side).
 */
export function PendingRegistrationsTab({ semesterId, visible, onPendingChange, onVerified }: Props) {
  const [link, setLink] = useState<EnrollmentLinkState | null>(null);
  /** Iisang paraan ng pag-verify (Settings): EMAIL = link sa email; MANUAL = ang coordinator ang nagve-verify */
  const [mode, setMode] = useState<"EMAIL" | "MANUAL">("EMAIL");
  const [viewing, setViewing] = useState<number | null>(null);
  // Batch 14: paghahambing bago iugnay sa record na idinagdag ng coordinator
  const [comparing, setComparing] = useState<Row | null>(null);
  const manual = mode === "MANUAL";
  const [failed, setFailed] = useState(false);
  const [data, setData] = useState<RegistrationPage | null>(null);
  const [filter, setFilter] = useState<RegistrationGroup>("APPROVAL");
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search.trim(), 300);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<number>(loadSize);
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [busy, setBusy] = useState<number | "bulk" | null>(null);
  const [closing, setClosing] = useState<Closing | null>(null);
  const [verifying, setVerifying] = useState<Verifying | null>(null);
  const [reason, setReason] = useState("");
  const [bulkResult, setBulkResult] = useState<{ title: string; doneLabel: string; data: BulkItemsResult } | null>(null);

  const lastPending = useRef<number | null>(null);
  const pickedFilter = useRef(false);
  const requestSeq = useRef(0);
  const pendingCb = useRef(onPendingChange);
  useEffect(() => {
    pendingCb.current = onPendingChange;
  });

  const load = useCallback(() => {
    const seq = ++requestSeq.current;
    return Promise.all([
      api.get<EnrollmentLinkState>(LINK, { params: { semesterId } }),
      api.get<RegistrationPage>(`${REG}/page`, { params: { semesterId, group: filter, q: q || undefined, page, size } }),
      api.get<{ registrationVerification?: "EMAIL" | "MANUAL" }>("/coordinator/settings").catch(() => null),
    ])
      .then(([state, res, settings]) => {
        if (seq !== requestSeq.current) return; // may mas bagong request (ibang filter/pahina)
        const counts = { ...EMPTY_COUNTS, ...res.data.counts };
        const isManual = settings?.data.registrationVerification === "MANUAL";
        if (settings) setMode(isManual ? "MANUAL" : "EMAIL");
        setLink(state.data);
        setFailed(false);
        // Unang bukas: ipakita ang may kailangang gawin; kung wala, ang mga bagong account
        if (!pickedFilter.current) {
          pickedFilter.current = true;
          if (isManual && counts.EMAIL > 0 && counts.APPROVAL === 0 && filter === "APPROVAL") {
            setFilter("EMAIL");
            return;
          }
          if (counts.APPROVAL === 0 && filter === "APPROVAL") {
            setFilter("CREATED");
            return;
          }
        }
        setData({ ...res.data, counts });
        if (res.data.page !== page) setPage(res.data.page); // lumampas (hal. naubos ang huling pahina)
        // Alisin sa pinili ang wala na sa pahina (na-approve ng iba, nag-verify ang student, atbp.)
        const ids = new Set(res.data.items.map((r) => r.id));
        setSelected((prev) => {
          const next = new Set([...prev].filter((id) => ids.has(id)));
          return next.size === prev.size ? prev : next;
        });
        // Sa mano-mano, kasama sa "naghihintay sa akin" ang hindi pa vine-verify
        const pending = counts.APPROVAL + (isManual ? counts.EMAIL : 0);
        if (lastPending.current !== null && pending > lastPending.current) {
          const n = pending - lastPending.current;
          notify.success(`${n} new registration${n === 1 ? "" : "s"} waiting for you.`);
        }
        lastPending.current = pending;
        pendingCb.current(pending);
      })
      .catch(() => {
        if (seq === requestSeq.current) setFailed(true);
      });
  }, [semesterId, filter, q, page, size]);

  // Bagong semester = bagong component (key sa Students page), kaya walang kailangang i-reset dito
  useEffect(() => {
    void load();
  }, [load]);

  // Mas madalas habang nakabukas ang tab (habang nag-i-scan ng QR ang klase)
  useEffect(() => {
    const id = window.setInterval(() => void load(), visible ? 8000 : 30000);
    return () => window.clearInterval(id);
  }, [load, visible]);

  // Refresh sa top nav: kunin ulit nang hindi binabago ang filter o ang bukas na dialog
  useOnRefresh(() => void load());

  // Ang pinili ay para sa pahinang nakikita: nililinis kapag nagpalit ng filter, hinahanap, pahina o laki.
  // Bagong hinahanap: balik sa unang pahina (inaayos habang nire-render, hindi sa effect).
  const [shownQ, setShownQ] = useState(q);
  if (q !== shownQ) {
    setShownQ(q);
    setPage(0);
    setSelected(new Set());
  }

  function changeFilter(f: RegistrationGroup) {
    setFilter(f);
    setPage(0);
    setSelected(new Set());
  }

  function changePage(p: number) {
    setPage(p);
    setSelected(new Set());
  }

  function changeSize(v: number) {
    saveSize(v);
    setSize(v);
    setPage(0);
    setSelected(new Set());
  }

  const rows = data?.items ?? [];
  const counts = data?.counts ?? EMPTY_COUNTS;
  const total = data?.total ?? 0;
  const loaded = data !== null;
  const selectable = filter === "EMAIL" || filter === "APPROVAL";
  const selectedIds = rows.filter((r) => selected.has(r.id)).map((r) => r.id);
  const allSelected = rows.length > 0 && rows.every((r) => selected.has(r.id));
  const pages = Math.max(1, Math.ceil(total / size));
  const from = total === 0 ? 0 : page * size + 1;
  const to = Math.min(total, (page + 1) * size);

  function toggle(id: number, on: boolean) {
    setSelected((prev) => {
      const next = new Set(prev);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  function toggleAll(on: boolean) {
    setSelected(on ? new Set(rows.map((r) => r.id)) : new Set());
  }

  function replaceRow(row: Row) {
    setData((cur) => (cur ? { ...cur, items: cur.items.map((x) => (x.id === row.id ? row : x)) } : cur));
  }

  async function save(r: Row, field: EditField, value: string) {
    const res = await api.patch<Row>(`${REG}/${r.id}`, { [field]: value });
    replaceRow(res.data);
    if (field === "email") notify.success(`Email changed. We sent a new verification link to ${res.data.email}.`);
  }

  async function approve(r: Row) {
    setBusy(r.id);
    try {
      await api.post(`${REG}/${r.id}/verify`);
      notify.success(r.linkStudentId != null
        ? `${displayName(r)} is linked to your record and can now sign in.`
        : `${displayName(r)} is approved and added to your students.`);
      toggle(r.id, false);
      onVerified();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't approve this registration."));
    } finally {
      setBusy(null);
      void load();
    }
  }

  /** Bulk: toast kapag maayos lahat, dialog kapag may hindi nagawa o may tala */
  function showBulk(res: BulkItemsResult, title: string, doneLabel: string, okText: (n: number) => string) {
    if (needsResultDialog(res)) setBulkResult({ title, doneLabel, data: res });
    else notify.success(okText(res.done));
  }

  async function bulkApprove() {
    if (selectedIds.length === 0) return;
    setBusy("bulk");
    try {
      const res = await api.post<BulkItemsResult>(`${REG}/bulk-verify`, { ids: selectedIds });
      if (res.data.done > 0) onVerified();
      showBulk(res.data, "Approve selected", "approved", (n) => `${n} student${n === 1 ? "" : "s"} approved.`);
      setSelected(new Set());
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't approve the selected registrations."));
    } finally {
      setBusy(null);
      void load();
    }
  }

  async function confirmVerify() {
    if (!verifying) return;
    const target = verifying;
    setBusy(target.kind === "one" ? target.row.id : "bulk");
    try {
      if (target.kind === "one") {
        const res = await api.post<ManualVerifyResult>(`${REG}/${target.row.id}/verify-email`);
        if (res.data.result === "created") onVerified();
        if (res.data.emailSent === false) notify.info(res.data.message);
        else notify.success(res.data.message);
        toggle(target.row.id, false);
      } else {
        const res = await api.post<BulkItemsResult>(`${REG}/bulk-verify-email`, { ids: target.ids });
        if (res.data.done > 0) onVerified();
        showBulk(res.data, "Verify selected", "verified", (n) => `${n} student${n === 1 ? "" : "s"} verified.`);
        setSelected(new Set());
      }
      setVerifying(null);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't verify this registration."));
    } finally {
      setBusy(null);
      void load();
    }
  }

  async function resend(r: Row) {
    setBusy(r.id);
    try {
      const res = await api.post<{ sent: boolean; message: string }>(`${REG}/${r.id}/resend`);
      if (res.data.sent) notify.success(res.data.message);
      else notify.error(res.data.message);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't send the link."));
    } finally {
      setBusy(null);
      void load();
    }
  }

  async function close() {
    if (!closing) return;
    const why = reason.trim() || null;
    if (closing.kind === "bulk-reject") {
      setBusy("bulk");
      try {
        const res = await api.post<BulkItemsResult>(`${REG}/bulk-reject`, { ids: closing.ids, reason: why });
        showBulk(res.data, "Reject selected", "rejected", (n) => `${n} registration${n === 1 ? "" : "s"} rejected.`);
        setSelected(new Set());
        setClosing(null);
        setReason("");
      } catch (err) {
        notify.error(getErrorMessage(err, "Couldn't reject the selected registrations."));
      } finally {
        setBusy(null);
        void load();
      }
      return;
    }
    const { row: r, kind } = closing;
    setBusy(r.id);
    try {
      await api.post(`${REG}/${r.id}/${kind}`, { reason: why });
      notify.success(
        kind === "reject"
          ? `${displayName(r)}'s registration was rejected.`
          : `${displayName(r)}'s access was removed. We emailed them.`,
      );
      toggle(r.id, false);
      setClosing(null);
      setReason("");
      if (kind === "revoke") onVerified();
    } catch (err) {
      notify.error(getErrorMessage(err, kind === "reject" ? "Couldn't reject this registration." : "Couldn't revoke this account."));
    } finally {
      setBusy(null);
      void load();
    }
  }

  /** Mga field na puwedeng ayusin ng coordinator (hindi pa tapos na registration lang) */
  function editors(r: Row) {
    if (!editable(r)) {
      return {
        number: <span className="px-1 text-sm">{r.studentNumber}</span>,
        last: <span className="px-1 text-sm">{r.lastname}</span>,
        first: <span className="px-1 text-sm">{r.firstname}</span>,
        mi: <span className="px-1 text-sm">{r.middleInitial ?? ""}</span>,
        year: <span className="px-1 text-sm">{r.year ?? ""}</span>,
        gender: <span className="px-1 text-sm">{r.gender}</span>,
        course: <span className="px-1 text-sm">{r.course}</span>,
        email: <span className="block truncate px-1 text-sm" title={r.email}>{r.email}</span>,
      };
    }
    return {
      number: (
        <EditableCell value={r.studentNumber} label="Student ID" maxLength={50} validate={validNumber}
          onSave={(v) => save(r, "studentNumber", v)} />
      ),
      last: (
        <EditableCell value={r.lastname} label="Last name" maxLength={100} validate={required("Last name")}
          onSave={(v) => save(r, "lastname", v)} />
      ),
      first: (
        <EditableCell value={r.firstname} label="First name" maxLength={100} validate={required("First name")}
          onSave={(v) => save(r, "firstname", v)} />
      ),
      mi: (
        <EditableCell value={r.middleInitial} label="Middle initial" maxLength={2} validate={validInitial}
          onSave={(v) => save(r, "middleInitial", v)} />
      ),
      year: <SelectCell value={r.year} label="Year" options={YEARS} onSave={(v) => save(r, "year", v)} />,
      gender: <SelectCell value={r.gender} label="Sex at birth" options={GENDERS} onSave={(v) => save(r, "gender", v)} />,
      course: (
        <EditableCell value={r.course} label="Course / section" maxLength={50} validate={required("Course / section")}
          onSave={(v) => save(r, "course", v)} />
      ),
      // Email: puwedeng ayusin habang hindi pa ito na-verify ng student (magpapadala ng bagong link)
      email:
        r.status === "EMAIL_PENDING" ? (
          <EditableCell value={r.email} label="Email" maxLength={255} validate={validEmail}
            onSave={(v) => save(r, "email", v)} />
        ) : (
          <span className="block truncate px-1 text-sm" title={r.email}>{r.email}</span>
        ),
    };
  }

  /** Status at maikling detalye (kailan, dahilan) */
  function status(r: Row) {
    const b = r.status === "EMAIL_PENDING" && manual ? { ...BADGE.EMAIL_PENDING, label: "Waiting for you" } : BADGE[r.status];
    let detail = "";
    if (r.status === "EMAIL_PENDING") {
      detail = manual ? `Registered ${when(r.createdAt)}` : r.linkSentAt ? `Link sent ${when(r.linkSentAt)}` : "No link sent yet";
    }
    else if (r.status === "VERIFIED") detail = when(r.decidedAt);
    else if (r.status === "REJECTED" || r.status === "REVOKED") {
      detail = [when(r.decidedAt), r.rejectReason].filter(Boolean).join(" · ");
    }
    return (
      <div className="flex flex-col items-start gap-1">
        <span className="flex flex-wrap items-center gap-1">
          <span className={cn("whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-medium", b.className)}>{b.label}</span>
          {r.provider === "GOOGLE" && (
            <span className="whitespace-nowrap rounded-full border px-2 py-0.5 text-xs font-medium text-muted-foreground"
              title="Registered with Google. Google already verified this email.">
              Google
            </span>
          )}
        </span>
        {r.linkStudentId != null && (r.status === "PENDING" || r.status === "EMAIL_PENDING") && (
          <span className="flex items-center gap-1 text-xs" title="Same Student ID as a student you added. Approving links them to that record.">
            <Link2 className="h-3.5 w-3.5" aria-hidden /> Links to your record
            {r.linkMatch === "strong" ? " · same email" : r.linkMatch === "weak" ? " · check details" : ""}
          </span>
        )}
        {r.status === "PENDING" && !r.emailVerified && (
          <span className="flex items-center gap-1 text-xs text-amber-700 dark:text-amber-400" title="This registration was made before email verification existed.">
            <MailWarning className="h-3.5 w-3.5" /> Email not checked
          </span>
        )}
        {r.manuallyVerifiedAt && (
          <span className="flex items-center gap-1 text-xs text-muted-foreground" title="A coordinator verified this registration (not the email link).">
            <MailCheck className="h-3.5 w-3.5" /> Verified by coordinator · {when(r.manuallyVerifiedAt)}
          </span>
        )}
        {detail && <span className="text-xs text-muted-foreground">{detail}</span>}
      </div>
    );
  }

  function actions(r: Row, wide = false) {
    const btn = cn(!wide && "flex-1");
    const off = busy !== null;
    const rejectBtn = (
      <Button type="button" size="sm" variant="outline" disabled={off} className={btn}
        onClick={() => { setReason(""); setClosing({ row: r, kind: "reject" }); }}>
        <X className="h-4 w-4" /> Reject
      </Button>
    );
    switch (r.status) {
      case "PENDING":
        return (
          <div className={cn("flex gap-2", wide && "justify-end")}>
            {r.linkStudentId != null ? (
              <Button type="button" size="sm" disabled={off} onClick={() => setComparing(r)} className={btn}>
                <Link2 className="h-4 w-4" /> Compare and link
              </Button>
            ) : (
              <Button type="button" size="sm" disabled={off} onClick={() => void approve(r)} className={btn}>
                <Check className="h-4 w-4" /> {busy === r.id ? "Approving..." : "Approve"}
              </Button>
            )}
            {rejectBtn}
          </div>
        );
      case "EMAIL_PENDING":
        // Iisang paraan: mano-mano = Verify lang; email = Resend lang (ang student ang nagve-verify)
        return manual ? (
          <div className={cn("flex gap-2", wide && "justify-end")}>
            <Button type="button" size="sm" disabled={off} className={btn}
              onClick={() => setVerifying({ kind: "one", row: r })}>
              <Check className="h-4 w-4" /> {busy === r.id ? "Verifying..." : "Verify"}
            </Button>
            {rejectBtn}
          </div>
        ) : (
          <div className={cn("flex gap-2", wide && "justify-end")}>
            <Button type="button" size="sm" variant="outline" disabled={off} onClick={() => void resend(r)} className={btn}>
              <RotateCw className={cn("h-4 w-4", busy === r.id && "animate-spin")} /> Resend link
            </Button>
            {rejectBtn}
          </div>
        );
      case "VERIFIED":
        return (
          <div className={cn("flex gap-2", wide && "justify-end")}>
            {/* May account na: buong impormasyon at nagawa (read-only) */}
            {r.studentId !== null && (
              <Button type="button" size="sm" variant="outline" className={btn} onClick={() => setViewing(r.studentId)}>
                <Eye className="h-4 w-4" /> View more data
              </Button>
            )}
            <Button type="button" size="sm" variant="outline" disabled={off || r.studentId === null}
              className={cn(btn, "text-destructive hover:text-destructive")}
              onClick={() => { setReason(""); setClosing({ row: r, kind: "revoke" }); }}>
              <ShieldOff className="h-4 w-4" /> Revoke
            </Button>
          </div>
        );
      default:
        return null;
    }
  }

  const emptyText: Record<RegistrationGroup, string> = {
    APPROVAL: "No one is waiting for your approval.",
    EMAIL: manual ? "No one is waiting for you to verify them." : "No one is waiting to verify their email.",
    CREATED: "No accounts yet. Share the link or QR code with your students.",
    CLOSED: "No rejected or revoked registrations.",
  };

  const approvalOn = Boolean(link?.requireApproval);
  const verifyCount = verifying?.kind === "bulk" ? verifying.ids.length : 1;
  const nextStep = "The account will be created, and we'll email the student that it's ready.";

  return (
    <div className="flex flex-col gap-4">
      <EnrollmentLinkCard semesterId={semesterId} state={link} failed={failed} onChange={setLink} manualVerification={manual} />

      <div className="flex flex-col gap-1 rounded-lg bg-muted/60 px-3 py-2 text-xs text-muted-foreground">
        <p>
          <span className="font-medium text-foreground">Verification: {manual ? "you verify each student" : "email link"}</span>
          {" · "}
          <Link to="/settings" className="underline underline-offset-2">Change in Settings</Link>
        </p>
        <p>
          {manual
            ? "No email is sent. New registrations wait in Awaiting verification: check their details (tap a value to fix it) and verify them. Their account is then created and we email them."
            : <>Students verify their email with the link we send. {approvalOn
              ? "Then they wait in Needs approval: check their details (tap a value to fix it) and approve."
              : "Their account is then created automatically and shows in Accounts created, where you can revoke it."}{" "}
              If a student didn't get the email, use Resend link. Unverified registrations are removed after 7 days.</>}{" "}
          New accounts complete their profile on their first login.
        </p>
      </div>

      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="-mx-1 flex gap-1 overflow-x-auto px-1 pb-1" role="tablist" aria-label="Registration status">
          {FILTERS.map((f) => (
            <Button key={f.key} type="button" size="sm" role="tab" aria-selected={filter === f.key}
              variant={filter === f.key ? "default" : "outline"} className="shrink-0"
              onClick={() => changeFilter(f.key)}>
              {manual && f.manualLabel ? f.manualLabel : f.label}
              <span className="ml-1 tabular-nums opacity-80">{counts[f.key]}</span>
            </Button>
          ))}
        </div>
        <div className="relative w-full lg:w-72">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input value={search} onChange={(e) => setSearch(e.target.value)}
            placeholder="Search name, ID, email, course..." aria-label="Search registrations" className="pl-8" />
        </div>
      </div>

      {selectable && rows.length > 0 && (
        <div className="sticky top-0 z-10 flex flex-wrap items-center justify-between gap-2 rounded-lg border bg-card px-3 py-2">
          <label className="flex min-h-11 items-center gap-2 text-sm md:min-h-0">
            <input type="checkbox" className="h-5 w-5 accent-primary md:h-4 md:w-4" checked={allSelected}
              onChange={(e) => toggleAll(e.target.checked)} aria-label="Select all on this page" />
            {selectedIds.length > 0 ? `${selectedIds.length} selected on this page` : "Select all (this page)"}
          </label>
          <div className="flex w-full gap-2 sm:w-auto">
            {filter === "EMAIL" ? (
              manual && (
                <Button type="button" size="sm" className="flex-1 sm:flex-none"
                  disabled={selectedIds.length === 0 || busy !== null}
                  onClick={() => setVerifying({ kind: "bulk", ids: selectedIds })}>
                  <Check className="h-4 w-4" />
                  {busy === "bulk" && verifying ? "Verifying..." : `Verify${selectedIds.length ? ` (${selectedIds.length})` : ""}`}
                </Button>
              )
            ) : (
              <Button type="button" size="sm" className="flex-1 sm:flex-none"
                disabled={selectedIds.length === 0 || busy !== null} onClick={() => void bulkApprove()}>
                <Check className="h-4 w-4" />
                {busy === "bulk" && !closing && !verifying ? "Approving..." : `Approve${selectedIds.length ? ` (${selectedIds.length})` : ""}`}
              </Button>
            )}
            <Button type="button" size="sm" variant="outline" className="flex-1 sm:flex-none"
              disabled={selectedIds.length === 0 || busy !== null}
              onClick={() => { setReason(""); setClosing({ kind: "bulk-reject", ids: selectedIds }); }}>
              <X className="h-4 w-4" /> Reject{selectedIds.length ? ` (${selectedIds.length})` : ""}
            </Button>
          </div>
        </div>
      )}

      {!loaded && !failed && <p className="py-10 text-center text-sm text-muted-foreground">Loading registrations...</p>}
      {!loaded && failed && (
        <p className="py-10 text-center text-sm text-muted-foreground">Couldn't load registrations. Check your connection.</p>
      )}

      {loaded && rows.length === 0 && (
        <div className="flex flex-col items-center gap-2 rounded-xl border bg-card py-12 text-center">
          <Inbox className="h-8 w-8 text-muted-foreground" />
          <p className="px-4 text-sm text-muted-foreground">{q ? "No registrations match your search." : emptyText[filter]}</p>
        </div>
      )}

      {loaded && rows.length > 0 && (
        <>
          {/* Phone: cards */}
          <ul className="flex flex-col gap-3 md:hidden">
            {rows.map((r) => {
              const e = editors(r);
              return (
                <li key={r.id} className="rounded-xl border bg-card p-3">
                  <div className="mb-2 flex items-start gap-3">
                    {selectable && (
                      <label className="-m-2 flex h-11 w-11 shrink-0 items-center justify-center">
                        <input type="checkbox" className="h-5 w-5 accent-primary"
                          checked={selected.has(r.id)} onChange={(ev) => toggle(r.id, ev.target.checked)}
                          aria-label={`Select ${displayName(r)}`} />
                      </label>
                    )}
                    <div className="min-w-0 flex-1">
                      <p className="font-medium leading-snug">{displayName(r)}</p>
                      <p className="text-xs text-muted-foreground">Registered {when(r.createdAt)}</p>
                    </div>
                  </div>
                  <div className="mb-3">{status(r)}</div>
                  <dl className="mb-3 grid grid-cols-2 gap-x-3 gap-y-1 text-xs">
                    {[
                      ["Student ID", e.number], ["Course / section", e.course],
                      ["Last name", e.last], ["First name", e.first],
                      ["M.I.", e.mi], ["Year", e.year], ["Sex at birth", e.gender],
                    ].map(([label, node]) => (
                      <div key={label as string} className="min-w-0">
                        <dt className="px-1 text-muted-foreground">{label}</dt>
                        <dd>{node}</dd>
                      </div>
                    ))}
                    <div className="col-span-2 min-w-0">
                      <dt className="px-1 text-muted-foreground">Email</dt>
                      <dd>{e.email}</dd>
                    </div>
                  </dl>
                  {actions(r)}
                </li>
              );
            })}
          </ul>

          {/* Desktop: table */}
          <div className="hidden overflow-x-auto rounded-xl border bg-card md:block">
            <table className="w-full min-w-[1080px] text-sm">
              <thead className="border-b text-left text-xs text-muted-foreground">
                <tr>
                  {selectable && <th className="w-10 px-3 py-2" />}
                  <th className="px-2 py-2 font-medium">Student ID</th>
                  <th className="px-2 py-2 font-medium">Last name</th>
                  <th className="px-2 py-2 font-medium">First name</th>
                  <th className="w-16 px-2 py-2 font-medium">M.I.</th>
                  <th className="px-2 py-2 font-medium">Year</th>
                  <th className="px-2 py-2 font-medium">Sex</th>
                  <th className="px-2 py-2 font-medium">Course / section</th>
                  <th className="px-2 py-2 font-medium">Email</th>
                  <th className="px-2 py-2 font-medium">Status</th>
                  <th className="px-3 py-2 text-right font-medium">Actions</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => {
                  const e = editors(r);
                  return (
                    <tr key={r.id} className="border-b align-top last:border-0">
                      {selectable && (
                        <td className="px-3 py-2">
                          <input type="checkbox" className="h-4 w-4 accent-primary" checked={selected.has(r.id)}
                            onChange={(ev) => toggle(r.id, ev.target.checked)} aria-label={`Select ${displayName(r)}`} />
                        </td>
                      )}
                      <td className="px-1 py-1">{e.number}</td>
                      <td className="px-1 py-1">{e.last}</td>
                      <td className="px-1 py-1">{e.first}</td>
                      <td className="px-1 py-1">{e.mi}</td>
                      <td className="px-1 py-1">{e.year}</td>
                      <td className="px-1 py-1">{e.gender}</td>
                      <td className="px-1 py-1">{e.course}</td>
                      <td className="px-1 py-1">
                        <div className="max-w-[220px]">{e.email}</div>
                        <div className="px-1 text-xs text-muted-foreground">{when(r.createdAt)}</div>
                      </td>
                      <td className="px-2 py-2">{status(r)}</td>
                      <td className="px-3 py-2">{actions(r, true)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </>
      )}

      {loaded && total > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
          <p className="text-muted-foreground tabular-nums">
            Showing {from}–{to} of {total}
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <label className="flex items-center gap-2 text-muted-foreground">
              Rows
              <select value={size} aria-label="Rows per page"
                className="h-9 rounded-md border bg-background px-2 text-sm text-foreground pointer-coarse:h-11"
                onChange={(e) => changeSize(Number(e.target.value))}>
                {PAGE_SIZES.map((n) => <option key={n} value={n}>{n}</option>)}
              </select>
            </label>
            <Button type="button" size="sm" variant="outline" disabled={page === 0}
              onClick={() => changePage(Math.max(0, page - 1))} aria-label="Previous page">
              <ChevronLeft className="h-4 w-4" /> Prev
            </Button>
            <span className="tabular-nums text-muted-foreground">{page + 1} / {pages}</span>
            <Button type="button" size="sm" variant="outline" disabled={page + 1 >= pages}
              onClick={() => changePage(page + 1)} aria-label="Next page">
              Next <ChevronRight className="h-4 w-4" />
            </Button>
          </div>
        </div>
      )}

      <Dialog open={verifying !== null} onOpenChange={(open) => { if (!open && busy === null) setVerifying(null); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>
              {verifying?.kind === "bulk"
                ? `Verify ${verifyCount} student${verifyCount === 1 ? "" : "s"}?`
                : "Verify this student?"}
            </DialogTitle>
            <DialogDescription>
              Check that the details and email are right and belong to your student (tap a value in the list to fix it
              first). {nextStep}
            </DialogDescription>
          </DialogHeader>
          {verifying?.kind === "one" && (
            <div className="rounded-lg border bg-muted/40 p-3 text-sm">
              <p className="font-medium">{displayName(verifying.row)}</p>
              <p className="text-muted-foreground">{maskEmail(verifying.row.email)}</p>
            </div>
          )}
          {verifying?.kind === "bulk" && (
            <p className="text-sm text-muted-foreground">
              Each one is checked again: if an email is already used by another account, that one is skipped and
              you'll see why.
            </p>
          )}
          <DialogFooter>
            <Button type="button" variant="outline" disabled={busy !== null} onClick={() => setVerifying(null)}>
              Cancel
            </Button>
            <Button type="button" disabled={busy !== null} onClick={() => void confirmVerify()}>
              <MailCheck className="h-4 w-4" />
              {busy !== null ? "Verifying..." : verifying?.kind === "bulk" ? `Verify ${verifyCount}` : "Verify"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={closing !== null} onOpenChange={(open) => { if (!open && busy === null) setClosing(null); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>
              {closing?.kind === "revoke"
                ? "Revoke this account?"
                : closing?.kind === "bulk-reject"
                  ? `Reject ${closing.ids.length} registration${closing.ids.length === 1 ? "" : "s"}?`
                  : "Reject this registration?"}
            </DialogTitle>
            <DialogDescription>
              {closing?.kind === "revoke"
                ? `${displayName(closing.row)} won't be able to log in anymore, and we'll email them that their access was removed. They'll see your reason if they try to log in. You can restore them later from your archived students.`
                : closing?.kind === "bulk-reject"
                  ? "They won't get an account. They'll see your reason when they try to log in, and they can register again with the correct details."
                  : `${closing ? displayName(closing.row) : ""} won't get an account. They'll see your reason when they try to log in, and they can register again with the correct details.`}
            </DialogDescription>
          </DialogHeader>
          <label className="flex flex-col gap-1.5 text-sm">
            <span className="font-medium">
              Reason <span className="font-normal text-muted-foreground">(optional{closing?.kind === "bulk-reject" ? ", used for all" : ""})</span>
            </span>
            <Textarea value={reason} maxLength={300} rows={3} onChange={(e) => setReason(e.target.value)}
              placeholder="For example: Not in my class list this semester." />
            <span className="text-right text-xs text-muted-foreground">{reason.length}/300</span>
          </label>
          <DialogFooter>
            <Button type="button" variant="outline" disabled={busy !== null} onClick={() => setClosing(null)}>
              Cancel
            </Button>
            <Button type="button" variant="destructive" disabled={busy !== null} onClick={() => void close()}>
              {busy !== null
                ? closing?.kind === "revoke" ? "Revoking..." : "Rejecting..."
                : closing?.kind === "revoke" ? "Revoke access" : "Reject"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <BulkResultDialog result={bulkResult} onClose={() => setBulkResult(null)} />
      <StudentSummarySheet studentId={viewing} onClose={() => setViewing(null)} />

      <LinkCompareSheet registrationId={comparing?.id ?? null} busy={busy !== null} onClose={() => setComparing(null)}
        onLink={() => { const r = comparing; setComparing(null); if (r) void approve(r); }}
        onReject={() => { const r = comparing; setComparing(null); if (r) { setReason(""); setClosing({ row: r, kind: "reject" }); } }} />
    </div>
  );
}
