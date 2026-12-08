import { useState, type ReactNode } from "react";
import { ChevronDown, Paperclip } from "lucide-react";
import { openExternalLink } from "@/lib/files";
import {
  PERIOD_CATEGORIES,
  PERIOD_FILES_MAX,
  PERIOD_TITLE_MAX,
  categoryLabel,
  defaultCategory,
  periodFilesBase,
  type PeriodCategory,
  type PeriodMaterial,
} from "@/lib/periodFiles";
import { useFilePreview } from "@/hooks/useFilePreview";
import type { PeriodFilesState } from "@/hooks/usePeriodFiles";
import { AttachmentPicker } from "@/components/requirements/AttachmentPicker";
import { MaterialChip } from "@/components/requirements/MaterialChip";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { cn } from "@/lib/utils";


interface PeriodFilesSectionProps {
  state: PeriodFilesState;
  onProblem: (message: string) => void;
  disabled?: boolean;
  /** Bukas na agad (hal. sa Edit kapag may file na) */
  defaultOpen?: boolean;
}

/** Title at uri ng isang file (bago o naka-save na) */
function FileRow({
  chip,
  title,
  category,
  onTitle,
  onCategory,
  idPrefix,
  disabled,
}: {
  chip: ReactNode;
  title: string;
  category: string;
  onTitle: (v: string) => void;
  onCategory: (v: PeriodCategory) => void;
  idPrefix: string;
  disabled?: boolean;
}) {
  return (
    <div className="flex flex-col gap-2 rounded-lg border bg-muted/20 p-2">
      {chip}
      <div className="grid gap-2 sm:grid-cols-[1fr_12rem]">
        <div className="flex flex-col gap-1">
          <label htmlFor={`${idPrefix}-title`} className="text-xs text-muted-foreground">
            Title (optional)
          </label>
          <Input
            id={`${idPrefix}-title`}
            value={title}
            maxLength={PERIOD_TITLE_MAX}
            placeholder="e.g. Weekly report form"
            disabled={disabled}
            onChange={(e) => onTitle(e.target.value)}
          />
        </div>
        <div className="flex flex-col gap-1 [&>div]:w-full">
          <label htmlFor={`${idPrefix}-kind`} className="text-xs text-muted-foreground">
            Kind
          </label>
          <NativeSelect
            id={`${idPrefix}-kind`}
            className="w-full"
            value={category}
            disabled={disabled}
            onChange={(e) => onCategory(e.target.value as PeriodCategory)}
          >
            {PERIOD_CATEGORIES.map((c) => (
              <NativeSelectOption key={c.value} value={c.value}>
                {c.label}
              </NativeSelectOption>
            ))}
          </NativeSelect>
        </div>
      </div>
    </div>
  );
}

export function PeriodFilesSection({ state, onProblem, disabled, defaultOpen }: PeriodFilesSectionProps) {
  const preview = useFilePreview();
  const count = state.visible.length + state.pending.length + (state.template ? 1 : 0);
  const [open, setOpen] = useState(Boolean(defaultOpen));
  const shown = open || count > 0;
  const noun = state.type === "weekly" ? "this week" : "this month";

  function openExisting(m: PeriodMaterial) {
    if (state.periodId === null) return;
    const base = periodFilesBase(state.type, state.periodId);
    preview.show(
      state.visible.map((x) => ({
        name: x.name,
        path: `${base}/${x.id}/file`,
        size: x.size,
        contentType: x.contentType,
      })),
      state.visible.indexOf(m),
    );
  }

  const files = state.pending.map((p) => p.file);

  return (
    <div className="flex flex-col gap-2">
      <button
        type="button"
        aria-expanded={shown}
        onClick={() => setOpen((v) => !v)}
        disabled={count > 0}
        className="flex w-full items-center gap-2 rounded-md text-left text-sm font-medium outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-default"
      >
        <Paperclip className="h-4 w-4 text-muted-foreground" />
        <span className="flex-1">
          {count > 0 ? "Files for students" : "Add files (optional)"}
          {count > 0 && <span className="ml-1 text-muted-foreground">({count})</span>}
        </span>
        {count === 0 && <ChevronDown className={cn("h-4 w-4 text-muted-foreground transition-transform", shown && "rotate-180")} />}
      </button>

      {shown && (
        <>
          <p className="text-xs text-muted-foreground">
            Forms or guides for {noun}, e.g. a blank weekly report or DTR form. Your deployed students can view and
            download them.
          </p>
          <AttachmentPicker
            label={null}
            allowLinks={false}
            existing={state.visible}
            files={files}
            links={[]}
            maxTotal={PERIOD_FILES_MAX}
            limitText={`You can add up to 10 new files at a time, and ${PERIOD_FILES_MAX} files in a period.`}
            onFilesChange={state.setFiles}
            onLinksChange={() => {}}
            onRemoveExisting={state.remove}
            onProblem={onProblem}
            progress={state.progress}
            before={
              state.template ? (
                <MaterialChip
                  kind="FILE"
                  name={state.template.name}
                  kindLabel="Template (added before)"
                  onOpen={
                    state.template.url
                      ? () => {
                          openExternalLink(state.template!.url!);
                        }
                      : undefined
                  }
                />
              ) : null
            }
            renderExisting={(m, remove) => {
              const pm = m as PeriodMaterial;
              const edit = state.edits[pm.id];
              return (
                <FileRow
                  idPrefix={`pf-${pm.id}`}
                  disabled={disabled}
                  chip={
                    <MaterialChip
                      kind="FILE"
                      name={pm.name}
                      size={pm.size}
                      contentType={pm.contentType}
                      kindLabel={categoryLabel(edit?.category ?? pm.category)}
                      onOpen={() => openExisting(pm)}
                      onRemove={disabled ? undefined : remove}
                    />
                  }
                  title={edit?.title ?? pm.title ?? ""}
                  category={edit?.category ?? pm.category ?? defaultCategory(state.type)}
                  onTitle={(v) => state.editExisting(pm, { title: v })}
                  onCategory={(v) => state.editExisting(pm, { category: v })}
                />
              );
            }}
            renderFile={(f, remove) => {
              const p = state.pending.find((x) => x.file === f);
              if (!p) return null;
              return (
                <FileRow
                  idPrefix={`pn-${p.key}`}
                  disabled={disabled}
                  chip={
                    <MaterialChip
                      kind="FILE"
                      name={f.name}
                      size={f.size}
                      contentType={f.type}
                      badge="New"
                      kindLabel={categoryLabel(p.category)}
                      onRemove={disabled ? undefined : remove}
                    />
                  }
                  title={p.title}
                  category={p.category}
                  onTitle={(v) => state.updatePending(f, { title: v })}
                  onCategory={(v) => state.updatePending(f, { category: v })}
                />
              );
            }}
          />
        </>
      )}
      {preview.element}
    </div>
  );
}
