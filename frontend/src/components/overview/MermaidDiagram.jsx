import { useEffect, useId, useState } from "react";

/**
 * Renders a validated Mermaid flowchart. The mermaid package is imported here, on demand, so it is only
 * downloaded on the overview page. "strict" security makes Mermaid escape labels and ignore scripts and
 * click handlers; the backend has already rejected anything but a plain flowchart.
 *
 * @param {{ code: string, fallback: import("react").ReactNode }} props shown instead if rendering fails
 */
export default function MermaidDiagram({ code, fallback }) {
  const [result, setResult] = useState({ code: null, svg: null, failed: false });
  const diagramId = `overview-diagram-${useId().replace(/[^a-zA-Z0-9]/g, "")}`;

  useEffect(() => {
    let cancelled = false;
    import("mermaid")
      .then(async ({ default: mermaid }) => {
        mermaid.initialize({ startOnLoad: false, securityLevel: "strict", theme: "neutral" });
        const { svg } = await mermaid.render(diagramId, code);
        if (!cancelled) setResult({ code, svg, failed: false });
      })
      .catch(() => {
        if (!cancelled) setResult({ code, svg: null, failed: true });
      });
    return () => {
      cancelled = true;
    };
  }, [code, diagramId]);

  if (result.code !== code) {
    return <p className="overview-muted">Drawing diagram…</p>;
  }
  if (result.failed) {
    return fallback;
  }
  // The SVG comes from Mermaid in strict mode, which sanitizes it before returning it.
  return <div className="overview-diagram" dangerouslySetInnerHTML={{ __html: result.svg }} />;
}
