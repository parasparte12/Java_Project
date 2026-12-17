import ModeToggle from "../ModeToggle";
import SidebarTrigger from "../SidebarTrigger";
import "./dashboard.css";

export default function PageHeader({ title, description }) {
  return (
    <header className="dash-header">
      <div className="dash-header-top">
        <SidebarTrigger />
        <div className="dash-title-block">
          <h1 className="dash-title">{title}</h1>
          {description && <p className="dash-subtitle">{description}</p>}
        </div>
        <div className="dash-header-actions">
          <ModeToggle />
        </div>
      </div>
    </header>
  );
}