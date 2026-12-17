import { RefreshCw, Search } from "lucide-react";

import { cn } from "../../lib/utils";
import ModeToggle from "../ModeToggle";
import SidebarTrigger from "../SidebarTrigger";
import "./dashboard.css";

const VISIBILITY_OPTIONS = [
  { value: "all", label: "All" },
  { value: "public", label: "Public" },
  { value: "private", label: "Private" },
];

const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "READY", label: "Ready" },
  { value: "INDEXING", label: "Indexing" },
  { value: "PENDING", label: "New" },
  { value: "FAILED", label: "Failed" },
];

function PillGroup({ label, options, value, onChange }) {
  return (
    <div className="dash-filter-group" role="group" aria-label={label}>
      <span className="dash-filter-label">{label}</span>
      <div className="dash-pills">
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            className={cn("dash-pill", value === option.value && "is-active")}
            aria-pressed={value === option.value}
            onClick={() => onChange(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>
    </div>
  );
}

export default function DashboardHeader({
  search,
  onSearchChange,
  visibility,
  onVisibilityChange,
  status,
  onStatusChange,
  totalCount = 0,
  readyCount = 0,
  onSync,
  isSyncing = false,
}) {
  return (
    <header className="dash-header">
      <div className="dash-header-top">
        <SidebarTrigger />
        <div className="dash-title-block">
          <h1 className="dash-title">Repositories</h1>
          <p className="dash-subtitle">
            {totalCount} connected · {readyCount} ready
          </p>
        </div>
        <div className="dash-header-actions">
          <label className="dash-search">
            <Search size={16} />
            <input
              type="search"
              value={search}
              placeholder="Search repositories…"
              aria-label="Search repositories"
              onChange={(event) => onSearchChange(event.target.value)}
            />
          </label>
          <button
            type="button"
            className="dash-btn"
            onClick={onSync}
            disabled={isSyncing}
          >
            <RefreshCw size={16} className={cn(isSyncing && "dash-spin")} />
            Sync
          </button>
          <ModeToggle />
        </div>
      </div>

      <div className="dash-filters">
        <PillGroup
          label="Visibility"
          options={VISIBILITY_OPTIONS}
          value={visibility}
          onChange={onVisibilityChange}
        />
        <PillGroup
          label="Status"
          options={STATUS_OPTIONS}
          value={status}
          onChange={onStatusChange}
        />
      </div>
    </header>
  );
}