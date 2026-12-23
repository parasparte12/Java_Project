import { cn } from "../lib/utils";
import RepoLensIcon from "./RepoLensIcon";
import "./BrandMark.css";

export default function BrandMark({ className }) {
  return (
    <div className={cn("brand", className)}>
      <RepoLensIcon className="brand-icon" />
      <span className="brand-name">RepoLens</span>
    </div>
  );
}