type Props = {
  /** Clears the filters. Without it the state only says what happened. */
  onReset?: () => void;
};

/** Shown in place of the charts and table when the filters match no sale. */
export function EmptyState({ onReset }: Props) {
  return (
    <section className="card empty" role="status">
      <p className="empty-title">No sales match these filters</p>
      <p className="muted small">Widen the period or the price range, or remove a town or flat type.</p>
      {onReset && (
        <button type="button" className="btn" onClick={onReset}>
          Reset filters
        </button>
      )}
    </section>
  );
}
