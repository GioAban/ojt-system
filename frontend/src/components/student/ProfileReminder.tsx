import { useState } from "react";
import { Link } from "react-router-dom";
import { Info, TriangleAlert, X } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { buttonVariants } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import {
  FAMILY_NOTE, PHOTO_HINT, goToProfileItem, reminderItems, reminderTone, type ReminderItem,
} from "@/lib/profileReminder";

function key() {
  return `profile_reminder_hidden:${localStorage.getItem("email") ?? ""}`;
}

function hidden() {
  try {
    return sessionStorage.getItem(key()) === "1";
  } catch {
    return false;
  }
}

const ITEM = "h-auto min-h-8 whitespace-normal break-words bg-background text-left";

/** Isang kulang: link papunta sa Profile (sa Home) o button na nagbubukas ng Edit (sa Profile mismo) */
function ItemLink({ item, onProfile }: { item: ReminderItem; onProfile: boolean }) {
  const className = cn(buttonVariants({ variant: "outline", size: "sm" }), ITEM, item.optional && "border-dashed");
  if (onProfile) {
    return <button type="button" className={className} onClick={() => goToProfileItem(item.key)}>{item.label}</button>;
  }
  return <Link to={`/profile#${item.key}`} className={className}>{item.label}</Link>;
}

/**
 * Paalala kapag may kulang sa profile (Batch 16; ngayon ay nakalista kung ano ang kulang). Hindi nito pinipigilan
 * ang kahit ano. Dilaw kapag may kulang na kailangan; payak na hint kapag ang profile photo (opsyonal) lang ang wala.
 * Sa Home: may "Later" (nakatago hanggang sa susunod na sign in, sessionStorage, gaya ng dati). Sa Profile: walang
 * Later, at ang bawat item ay nagbubukas ng Edit ng card nito.
 */
export function ProfileReminder({ missing, photoVersion, onProfile = false }: {
  missing: string[] | undefined;
  /** undefined habang hindi pa alam (walang ipinapakitang photo hint) */
  photoVersion?: string | null;
  onProfile?: boolean;
}) {
  const [dismissed, setDismissed] = useState(() => !onProfile && hidden());
  const items = reminderItems(missing, photoVersion);
  const tone = reminderTone(items);
  // Hinihintay ang listahan mula sa server, para hindi lumabas ang photo hint bago malaman ang iba
  if (dismissed || missing === undefined || tone === null) return null;

  const later = !onProfile && (
    <button
      type="button"
      className={buttonVariants({ size: "sm", variant: "ghost" })}
      onClick={() => {
        try {
          sessionStorage.setItem(key(), "1");
        } catch {
          // wala
        }
        setDismissed(true);
      }}
    >
      <X aria-hidden /> Later
    </button>
  );

  if (tone === "info") {
    const photo = items[0];
    return (
      <Alert role="status" data-tone="info" className="mb-4 border-border bg-muted/40 text-foreground">
        <Info aria-hidden className="text-muted-foreground" />
        <AlertDescription className="flex flex-wrap items-center gap-x-3 gap-y-1 text-foreground">
          {onProfile ? (
            <button type="button" className="text-left font-medium underline underline-offset-4" onClick={() => goToProfileItem(photo.key)}>
              {PHOTO_HINT}
            </button>
          ) : (
            <Link to={`/profile#${photo.key}`} className="font-medium underline underline-offset-4">{PHOTO_HINT}</Link>
          )}
          {later}
        </AlertDescription>
      </Alert>
    );
  }

  const family = items.some((i) => i.key === "parent");
  return (
    <Alert
      role="status"
      data-tone="warning"
      className="mb-4 border-amber-400 bg-amber-50 text-amber-950 dark:border-amber-700 dark:bg-amber-950/40 dark:text-amber-50"
    >
      <TriangleAlert aria-hidden className="text-amber-700 dark:text-amber-400" />
      <AlertTitle>Finish your profile</AlertTitle>
      <AlertDescription className="text-amber-950 dark:text-amber-50">
        <p>Still empty. Your coordinator uses these for your OJT papers:</p>
        <ul className="mt-2 flex flex-wrap gap-2" aria-label="Still empty in your profile">
          {items.map((i) => (
            <li key={i.key} className="max-w-full">
              <ItemLink item={i} onProfile={onProfile} />
            </li>
          ))}
        </ul>
        {family && <p className="mt-2 text-xs">Parent&apos;s name and Guardian&apos;s name are both empty. {FAMILY_NOTE}</p>}
        {later && <div className="mt-2">{later}</div>}
      </AlertDescription>
    </Alert>
  );
}
