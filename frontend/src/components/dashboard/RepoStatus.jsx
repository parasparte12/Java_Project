import { cn } from "../../lib/utils";
import { indexStatusLabel } from "../../lib/repoStatus";

const VARIANTS = {
  READY: "status-ready",
  INDEXING: "status-indexing",
  FAILED: "status-failed",
};

export default function IndexStatusBadge({ status, className }) {
  return (
    <span
      className={cn(
        "status-badge",
        VARIANTS[status] ?? "status-pending",
        className,
      )}
    >
      {indexStatusLabel(status)}
    </span>
  );
}