import * as React from "react"
import { cn } from "cn"

/** Pulang * sa tabi ng kailangang field (iisang itsura sa lahat ng form). Binabasa ng screen reader bilang "required". */
function RequiredMark() {
  return (
    <>
      <span aria-hidden="true" className="text-destructive"> *</span>
      <span className="sr-only"> (required)</span>
    </>
  )
}

function Label({
  className,
  required = false,
  children,
  ...props
}: React.ComponentProps<"label"> & {
  /** Kailangang field: may pulang * sa dulo ng label */
  required?: boolean
}) {
  return (
    <label
      data-slot="label"
      className={cn(
        "flex items-center gap-2 text-sm leading-none font-medium select-none group-data-[disabled=true]:pointer-events-none group-data-[disabled=true]:opacity-50 peer-disabled:cursor-not-allowed peer-disabled:opacity-50",
        className
      )}
      {...props}
    >
      {required ? (
        // Iisang item sa flex, para nakadikit ang * sa teksto
        <span>
          {children}
          <RequiredMark />
        </span>
      ) : (
        children
      )}
    </label>
  )
}

export { Label, RequiredMark }
