/** Shown instead of an answer when the question is outside the data, or no sales match it. */
export function CannotAnswer({ reason }: { reason: string | null }) {
  return (
    <section className="card" role="status">
      <p className="empty-title">I cannot answer that from the data</p>
      <p>{reason ?? "The question is outside what the data covers."}</p>
    </section>
  );
}
