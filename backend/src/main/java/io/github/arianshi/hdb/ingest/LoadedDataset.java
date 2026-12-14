package io.github.arianshi.hdb.ingest;

import java.util.List;

/**
 * A cleaned dataset ready to be stored, with where it came from.
 *
 * @param sales the valid, de-duplicated sales
 * @param prov where the rows were read from
 * @param dq what cleaning dropped or noted
 */
public record LoadedDataset(List<Sale> sales, Provenance prov, DqReport dq) {}
