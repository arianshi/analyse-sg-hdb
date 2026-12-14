import type { SaleRow, SortKey, SortOrder, TransactionsPage } from "@/lib/types";
import { count, monthLabel, remainingLease, sgdExact, storeyLabel, titleCase } from "@/lib/format";

type Column = { label: string; key?: SortKey; cell: (r: SaleRow) => string };

const COLUMNS: Column[] = [
  { label: "Month", key: "month", cell: (r) => monthLabel(r.month) },
  { label: "Town", key: "town", cell: (r) => titleCase(r.town) },
  { label: "Flat type", cell: (r) => titleCase(r.flatType) },
  { label: "Block", cell: (r) => r.block },
  { label: "Street", cell: (r) => titleCase(r.streetName) },
  { label: "Storey", cell: (r) => storeyLabel(r.storeyRange) },
  { label: "Area (sqm)", key: "area", cell: (r) => count(r.floorAreaSqm) },
  { label: "Model", cell: (r) => titleCase(r.flatModel) },
  { label: "Lease began", key: "lease", cell: (r) => String(r.leaseCommenceYear) },
  { label: "Remaining lease", cell: (r) => remainingLease(r.remainingLeaseMonths) },
  { label: "Price", key: "price", cell: (r) => sgdExact(r.resalePrice) },
  { label: "Price per sqm", key: "psm", cell: (r) => sgdExact(r.pricePerSqm) },
];

/** A text column starts A to Z; every other sortable column starts with the largest value first. */
const firstOrder = (key: SortKey): SortOrder => (key === "town" ? "asc" : "desc");

type Props = {
  page: TransactionsPage;
  sort: SortKey;
  order: SortOrder;
  onSort: (key: SortKey, order: SortOrder) => void;
  onPage: (page: number) => void;
};

/** The sales on one page, sorted on the server. Each sortable header is a button that says which way it sorts. */
export function TransactionsTable({ page, sort, order, onSort, onPage }: Props) {
  const totalPages = Math.max(1, Math.ceil(page.total / page.size));
  const start = page.rows.length === 0 ? 0 : (page.page - 1) * page.size + 1;
  const end = start + page.rows.length - 1;

  const clickHeader = (key: SortKey) => {
    const next = key === sort ? (order === "asc" ? "desc" : "asc") : firstOrder(key);
    onSort(key, next);
  };

  return (
    <section className="card" aria-label="Transactions">
      <div className="scroll">
        <table className="data" aria-label="Transactions">
          <thead>
            <tr>
              {COLUMNS.map((c) => (
                <th
                  key={c.label}
                  scope="col"
                  aria-sort={
                    c.key === undefined ? undefined : c.key === sort ? (order === "asc" ? "ascending" : "descending") : "none"
                  }
                >
                  {c.key === undefined ? (
                    c.label
                  ) : (
                    <button type="button" onClick={() => clickHeader(c.key as SortKey)}>
                      {c.label}
                    </button>
                  )}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {page.rows.map((r, i) => (
              <tr key={`${r.month}-${r.block}-${r.streetName}-${r.resalePrice}-${i}`}>
                {COLUMNS.map((c) => (
                  <td key={c.label}>{c.cell(r)}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="table-foot">
        <p className="muted small">{`Showing ${start}–${end} of ${count(page.total)}`}</p>
        <div className="field-row">
          <button type="button" className="btn small" disabled={page.page <= 1} onClick={() => onPage(page.page - 1)}>
            Previous
          </button>
          <span className="small">{`Page ${page.page} of ${totalPages}`}</span>
          <button type="button" className="btn small" disabled={page.page >= totalPages} onClick={() => onPage(page.page + 1)}>
            Next
          </button>
        </div>
      </div>
    </section>
  );
}
