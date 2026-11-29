import { useEffect, useState } from "react";

/** Ang value pagkatapos ng `delay` ms na walang pagbabago (hal. search habang nagta-type) */
export function useDebouncedValue<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const id = window.setTimeout(() => setDebounced(value), delay);
    return () => window.clearTimeout(id);
  }, [value, delay]);
  return debounced;
}
