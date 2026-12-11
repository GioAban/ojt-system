import { useState } from "react";
import { Pencil } from "lucide-react";
import api from "@/lib/api";
import { notify } from "@/lib/notify";
import { isOldAddress } from "@/lib/address";
import type { StudentProfile } from "@/types/studentProfile";
import { Button } from "@/components/ui/button";
import { AddressEditDialog } from "@/components/address/AddressEditDialog";
import { UpdateAddressNudge } from "@/components/address/UpdateAddressNudge";
import { PROFILE_LABELS } from "@/lib/profileLabels";

/**
 * Batch 29: ang address ng student sa sariling Profile. Bahagi-bahagi lang (walang buong tinype para sa student);
 * ang lumang tinype ay ipinapakita kasama ang "Update address" (hindi pinipilit).
 */
export function ProfileAddress({ profile, onSaved }: { profile: StudentProfile; onSaved: (p: StudentProfile) => void }) {
  const [open, setOpen] = useState(false);
  const address = profile.details?.address ?? null;
  const parts = profile.details?.addressParts ?? null;
  const old = isOldAddress(address, parts);

  return (
    <div className="flex flex-col gap-1">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <p className="text-xs text-muted-foreground">{PROFILE_LABELS.address}</p>
          <p className="break-words text-sm font-medium">
            {address || <span className="font-normal text-muted-foreground">—</span>}
          </p>
        </div>
        <Button type="button" variant="outline" size="sm" onClick={() => setOpen(true)} aria-label="Edit address">
          <Pencil className="h-3.5 w-3.5" /> Edit
        </Button>
      </div>
      {old && <UpdateAddressNudge onUpdate={() => setOpen(true)} />}
      <AddressEditDialog
        open={open}
        onOpenChange={setOpen}
        title="Your address"
        description="Choose your province, city or municipality, and barangay. Your coordinator sees this address."
        address={address}
        parts={parts}
        onSave={async ({ addressParts }) => {
          const res = await api.patch<StudentProfile>("/student/profile", { addressParts });
          notify.success("Address saved.");
          onSaved(res.data);
        }}
      />
    </div>
  );
}
