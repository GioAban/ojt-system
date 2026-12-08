import { PLATE_LOGO, PLATE_LOGO_ALT, plateNameFontSize, plateView, type PlateSource } from "@/lib/plateName";

/**
 * Batch 25: name plate sa itaas ng Profile ng student, kahawig ng sample (reference/nameplate-sample.jpeg).
 * Iisang layout sa phone at laptop: lahat ng sukat ay ayon sa lapad ng plate (cqw), may minimum para mabasa.
 * Hugis ~3.3:1 (frame kasama); navy ~40% sa itaas, puti ~60% sa ibaba; malaking emblem sa kaliwa na tumatawid
 * sa dalawang band. Pareho sa light at dark mode. Ang pangalan ang heading ng page. Walang print o download.
 */
export function NamePlate({ profile }: { profile: PlateSource }) {
  const v = plateView(profile);
  return (
    <section aria-labelledby="plate-name" className="@container mx-auto w-full max-w-[1100px]">
      {/* Makapal na mapusyaw na frame (puti na may kaunting itim, hindi bagong kulay) */}
      <div className="rounded-[4cqw] border border-black/15 bg-[color:color-mix(in_srgb,white_90%,black)] p-[2.2cqw]">
        {/* Ang plate: manipis na madilim na guhit sa loob ng frame */}
        <div className="relative overflow-hidden rounded-[1.6cqw] border-[length:max(1px,0.25cqw)] border-black/85 bg-white text-black">
          <div className="flex min-h-[10.5cqw] flex-col justify-center bg-plate-navy py-[0.8cqw] pl-[30cqw] pr-[3cqw] text-left">
            <p className="font-black uppercase leading-[1.05] tracking-[-0.01em] text-[color:color-mix(in_srgb,white_88%,var(--plate-navy))] text-[length:max(12px,3.8cqw)]">
              Urdaneta City University
            </p>
            {v.collegeName && (
              <p className="mt-[0.4cqw] break-words font-normal leading-tight text-white/90 text-[length:max(10px,2.25cqw)]">
                {v.collegeName}
              </p>
            )}
          </div>
          <div className="flex min-h-[14.5cqw] flex-col items-center justify-center py-[0.8cqw] pl-[21.5cqw] pr-[2.5cqw] text-center">
            <h1
              id="plate-name"
              className="break-words font-black leading-[1.02] tracking-[-0.03em] text-black/90 [overflow-wrap:anywhere]"
              style={{ fontSize: plateNameFontSize(v.name) }}
            >
              {v.name}
            </h1>
            {v.programName && (
              <p className="mt-[0.4cqw] break-words text-balance font-extrabold leading-[1.15] tracking-[-0.035em] text-black/85 text-[length:max(10px,2.2cqw)]">
                {v.programName}
              </p>
            )}
            <p className="mt-[0.2cqw] font-black leading-[1.1] tracking-[0.1em] text-black/90 text-[length:max(10px,2.1cqw)]">INTERN</p>
          </div>
          {/* Ang emblem: malaki sa kaliwa, tumatawid sa guhit ng navy at puti. Hindi iginuguhit; ang file mismo */}
          <img
            src={PLATE_LOGO}
            alt={PLATE_LOGO_ALT}
            className="pointer-events-none absolute left-[4.5cqw] top-[3.2cqw] h-[19.5cqw] w-auto select-none object-contain"
          />
        </div>
      </div>
    </section>
  );
}
