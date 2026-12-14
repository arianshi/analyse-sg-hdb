import { dataLabel } from "@/lib/format";
import type { Provenance } from "@/lib/types";

export type Section = "explorer" | "insights" | "ask";

const LINKS: { id: Section; label: string; href: string }[] = [
  { id: "explorer", label: "Explorer", href: "/" },
  { id: "insights", label: "Insights", href: "/insights" },
  { id: "ask", label: "Ask", href: "/ask" },
];

/** The page header: the app's name, the three pages, and where the data came from. */
export function Nav({ current, provenance }: { current: Section; provenance?: Provenance }) {
  return (
    <header className="topbar">
      <h1 className="brand">Analyse SG HDB</h1>
      <nav aria-label="Main" className="tabs">
        {LINKS.map((l) => (
          <a key={l.id} href={l.href} className="tab" aria-current={l.id === current ? "page" : undefined}>
            {l.label}
          </a>
        ))}
      </nav>
      {provenance && <span className="prov">{dataLabel(provenance)}</span>}
    </header>
  );
}
