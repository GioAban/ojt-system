import { useCallback, useEffect, useState } from "react";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { SearchableSelect } from "@/components/ui/combobox";
import { FormField } from "@/components/forms/FormField";
import {
  type AddressDraft, type AddressErrors, BARANGAY_MAX, formatDraft, STREET_MAX, withBarangay, withCity, withProvince,
} from "@/lib/address";
import {
  BARANGAY_NOT_LISTED, barangayOptions, cityOptions, loadPsgcIndex, loadPsgcProvince, provinceOptions, sourceLine,
  type PsgcIndex, type PsgcProvinceFile,
} from "@/lib/psgc";

/**
 * Batch 29: iisang address form para sa lahat (public request form, review, Add / Edit company, setup at Profile ng
 * student, Student drawer at ang dialog ng mga table).
 * Ayos: Street, Province, City / Municipality, Barangay, ZIP. Ang pagpalit ng province ay binubura ang city at
 * barangay; ang pagpalit ng city ay binubura ang barangay. Ang listahan ay kinukuha lang kapag kailangan.
 */
export function AddressFields({
  idPrefix,
  value,
  onChange,
  errors,
  disabled,
  showPreview = true,
}: {
  idPrefix: string;
  value: AddressDraft;
  onChange: (next: AddressDraft) => void;
  errors?: AddressErrors;
  disabled?: boolean;
  /** Ipakita ang buong address ("Shows as: …") */
  showPreview?: boolean;
}) {
  const [index, setIndex] = useState<PsgcIndex | null>(null);
  const [indexFailed, setIndexFailed] = useState(false);
  // Ang huling nakuhang province file (o pagkabigo), ayon sa code; ang hindi tugma sa napili ay hindi ginagamit
  const [loaded, setLoaded] = useState<{ code: string; file: PsgcProvinceFile | null; failed: boolean } | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let alive = true;
    loadPsgcIndex()
      .then((i) => { if (alive) { setIndex(i); setIndexFailed(false); } })
      .catch(() => { if (alive) setIndexFailed(true); });
    return () => { alive = false; };
  }, [attempt]);

  const provinceCode = value.provinceCode;
  useEffect(() => {
    if (!provinceCode) return;
    let alive = true;
    loadPsgcProvince(provinceCode)
      .then((file) => { if (alive) setLoaded({ code: provinceCode, file, failed: false }); })
      .catch(() => { if (alive) setLoaded({ code: provinceCode, file: null, failed: true }); });
    return () => { alive = false; };
  }, [provinceCode, attempt]);
  const current = loaded && loaded.code === provinceCode ? loaded : null;
  const province = current?.file ?? null;
  const provinceFailed = !!current?.failed;

  const retry = useCallback(() => {
    setLoaded(null);
    setAttempt((n) => n + 1);
  }, []);
  const e = errors ?? {};
  const id = (k: string) => `${idPrefix}-${k}`;
  const describedBy = (k: string, has: boolean) => (has ? `${id(k)}-error` : undefined);

  const failed = indexFailed || provinceFailed;
  const preview = formatDraft(value);
  const barangayValue = value.barangayTyped ? BARANGAY_NOT_LISTED : value.barangayCode;

  return (
    <div className="flex flex-col gap-4">
      <FormField id={id("street")} label="House no., street, building" error={e.addressStreet}
        hint="For example: 123 Rizal St., Unit 4">
        <Input
          id={id("street")}
          value={value.street}
          maxLength={STREET_MAX}
          autoComplete="street-address"
          disabled={disabled}
          aria-invalid={!!e.addressStreet || undefined}
          aria-describedby={describedBy("street", !!e.addressStreet)}
          onChange={(ev) => onChange({ ...value, street: ev.target.value })}
        />
      </FormField>

      {failed && (
        <div role="alert" className="flex flex-wrap items-center gap-2 rounded-md border border-destructive/40 bg-destructive/5 px-3 py-2 text-sm">
          <span>Couldn't load the list of places.</span>
          <Button type="button" variant="outline" size="sm" onClick={retry}>Retry</Button>
        </div>
      )}

      <FormField id={id("province")} label="Province" required error={e.addressProvince}>
        {index ? (
          <SearchableSelect
            id={id("province")}
            options={provinceOptions(index)}
            value={value.provinceCode}
            onChange={(code) => {
              const name = index.provinces.find((p) => p.code === code)?.name ?? "";
              onChange(withProvince(value, code, name));
            }}
            placeholder="Search province"
            invalid={!!e.addressProvince}
            disabled={disabled}
          />
        ) : indexFailed ? (
          <Input id={id("province")} disabled value={value.province} placeholder="Unavailable" />
        ) : (
          <Skeleton className="h-9 w-full pointer-coarse:h-11" aria-label="Loading provinces" />
        )}
      </FormField>

      <FormField id={id("city")} label="City / Municipality" required error={e.addressCity}
        hint={!value.provinceCode ? "Choose the province first." : undefined}>
        {index ? (
          <SearchableSelect
            id={id("city")}
            options={cityOptions(index, value.provinceCode)}
            value={value.cityCode}
            onChange={(code) => {
              const name = index.provinces.find((p) => p.code === value.provinceCode)
                ?.cities.find((c) => c.code === code)?.name ?? "";
              onChange(withCity(value, code, name));
            }}
            placeholder="Search city or municipality"
            invalid={!!e.addressCity}
            disabled={disabled || !value.provinceCode}
          />
        ) : (
          <Skeleton className="h-9 w-full pointer-coarse:h-11" aria-label="Loading cities" />
        )}
      </FormField>

      <FormField id={id("barangay")} label="Barangay" required error={value.barangayTyped ? undefined : e.addressBarangay}
        hint={!value.cityCode ? "Choose the city or municipality first." : undefined}>
        {value.cityCode && !province && !provinceFailed ? (
          <Skeleton className="h-9 w-full pointer-coarse:h-11" aria-label="Loading barangays" />
        ) : (
          <SearchableSelect
            id={id("barangay")}
            options={barangayOptions(province, value.cityCode)}
            value={barangayValue}
            onChange={(code) => {
              if (code === BARANGAY_NOT_LISTED) { onChange(withBarangay(value, null, "", true)); return; }
              const name = province?.cities[value.cityCode ?? ""]?.find(([c]) => c === code)?.[1] ?? "";
              onChange(withBarangay(value, code, name));
            }}
            placeholder="Search barangay"
            invalid={!value.barangayTyped && !!e.addressBarangay}
            disabled={disabled || !value.cityCode}
          />
        )}
      </FormField>

      {value.barangayTyped && (
        <FormField id={id("barangay-typed")} label="Type the barangay" required error={e.addressBarangay}
          hint="As it is written on your barangay documents.">
          <Input
            id={id("barangay-typed")}
            value={value.barangay}
            maxLength={BARANGAY_MAX}
            disabled={disabled}
            aria-invalid={!!e.addressBarangay || undefined}
            aria-describedby={describedBy("barangay-typed", !!e.addressBarangay)}
            onChange={(ev) => onChange({ ...value, barangay: ev.target.value })}
          />
        </FormField>
      )}

      <FormField id={id("zip")} label="ZIP code" error={e.addressZip}>
        <Input
          id={id("zip")}
          value={value.zip}
          inputMode="numeric"
          autoComplete="postal-code"
          maxLength={4}
          className="max-w-32"
          disabled={disabled}
          aria-invalid={!!e.addressZip || undefined}
          aria-describedby={describedBy("zip", !!e.addressZip)}
          onChange={(ev) => onChange({ ...value, zip: ev.target.value.replace(/\D/g, "").slice(0, 4) })}
        />
      </FormField>

      {showPreview && (
        <div className="rounded-md bg-muted/50 px-3 py-2 text-sm">
          <p className="text-xs text-muted-foreground">Shows as</p>
          <p className="break-words">{preview || "—"}</p>
          <p className="mt-1 text-[11px] text-muted-foreground">{sourceLine(index)}</p>
        </div>
      )}
    </div>
  );
}
