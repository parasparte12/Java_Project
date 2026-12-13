import { cn } from "../lib/utils";
import "./Spinner.css";

export default function Spinner({ className }) {
  return (
    <div
      className={cn("spinner", className)}
      role="status"
      aria-label="Loading"
    />
  );
}