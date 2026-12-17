import { PanelLeft } from "lucide-react";

import { useSidebar } from "./sidebarContext";

export default function SidebarTrigger() {
  const { toggle } = useSidebar();

  return (
    <button
      type="button"
      className="shell-trigger"
      aria-label="Toggle sidebar"
      onClick={toggle}
    >
      <PanelLeft size={18} />
    </button>
  );
}