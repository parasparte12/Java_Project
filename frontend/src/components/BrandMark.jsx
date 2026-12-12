import { cn } from "../lib/utils";
import DevPilotIcon from "./DevPilotIcon";
import "./BrandMark.css";

export default function BrandMark({ className }) {
  return (
    <div className={cn("brand", className)}>
      <DevPilotIcon className="brand-icon" />
      <span className="brand-name">DevPilot</span>
    </div>
  );
}