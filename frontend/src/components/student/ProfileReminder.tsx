import { useState } from "react";
import { Link } from "react-router-dom";
import { TriangleAlert, X } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { buttonVariants } from "@/components/ui/button";

const LABEL: Record<string, string> = {
  contact: "contact number",
  address: "address",
  birthday: "birthday",
  family: "parent or guardian",
  skills: "at least one skill",
};

/** Saan sa Profile pupunta para sa unang kulang */
const ANCHOR: Record<string, string> = {
  contact: "contact",
  address: "contact",
  birthday: "personal",
  family: "family",
  skills: "skills",
};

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

/** Ginagawang "a, b and c" ang listahan */
function joinWords(words: string[]) {
  if (words.length <= 1) return words.join("");
  return `${words.slice(0, -1).join(", ")} and ${words[words.length - 1]}`;
}

/**
 * Batch 16: dilaw na paalala sa Home kapag may kulang sa profile (dating harang na "Complete your profile").
 * Hindi nito pinipigilan ang kahit ano; maitatago hanggang sa susunod na sign in (sessionStorage).
 */
export function ProfileReminder({ missing }: { missing: string[] | undefined }) {
  const [dismissed, setDismissed] = useState(hidden);
  const known = (missing ?? []).filter((m) => LABEL[m]);
  if (dismissed || known.length === 0) return null;

  return (
    <Alert className="mb-4 border-amber-300 bg-amber-50 text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-100">
      <TriangleAlert aria-hidden />
      <AlertTitle>Finish your profile</AlertTitle>
      <AlertDescription className="text-amber-900/90 dark:text-amber-100/90">
        <p>Add your {joinWords(known.map((m) => LABEL[m]))}. Your coordinator uses these for your OJT papers.</p>
        <div className="mt-2 flex flex-wrap gap-2">
          <Link to={`/profile#${ANCHOR[known[0]]}`} className={buttonVariants({ size: "sm" })}>
            Open my profile
          </Link>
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
        </div>
      </AlertDescription>
    </Alert>
  );
}
