import { Info } from "lucide-react";

const TEXT = {
  weekly: {
    title: "Online weekly report editor is off",
    body: "Your coordinator turned off the online editor. Download the template if there is one, fill it out, and upload your signed weekly report.",
  },
  dtr: {
    title: "Online DTR maker is off",
    body: "Your coordinator turned off the online DTR maker. Download the template if there is one, fill it out, and upload your signed DTR.",
  },
  eval: {
    title: "Score encoding is off",
    body: "Your coordinator will encode the scores. Just upload the signed copy of your evaluation.",
  },
} as const;

/** Ipinapakita kapalit ng editor na pinatay ng coordinator; ang upload at Turn in ay gumagana pa rin */
export function FeatureOffNote({ feature }: { feature: keyof typeof TEXT }) {
  const t = TEXT[feature];
  return (
    <div className="flex items-start gap-3 rounded-lg border bg-muted/40 p-3 text-sm">
      <Info className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />
      <div className="min-w-0">
        <p className="font-medium">{t.title}</p>
        <p className="text-muted-foreground">
          {t.body} <span className="lg:hidden">Use the section below.</span>
          <span className="hidden lg:inline">Use the panel on the right.</span>
        </p>
      </div>
    </div>
  );
}
