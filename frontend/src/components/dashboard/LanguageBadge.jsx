import { cn } from "../../lib/utils";
import { getLanguageMeta } from "../../lib/languages";

export default function LanguageBadge({
  language,
  className,
  showLabel = true,
  iconSize = "md",
}) {
  const meta = getLanguageMeta(language);

  return (
    <div className={cn("lang-badge", className)}>
      <span
        className={cn("lang-icon", `lang-icon-${iconSize}`)}
        style={{ background: meta.bg, color: meta.fg }}
        aria-hidden="true"
      >
        {meta.short}
      </span>
      {showLabel && <span className="lang-label">{meta.label}</span>}
    </div>
  );
}