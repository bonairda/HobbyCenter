import { Api } from '../../api/api';
import { addToMyLedger } from '../../api/fn/ledger-controller/add-to-my-ledger';
import { deleteMyLedgerLot } from '../../api/fn/ledger-controller/delete-my-ledger-lot';
import { getMyLedgerStats } from '../../api/fn/ledger-controller/get-my-ledger-stats';
import { getMyLedgerReport } from '../../api/fn/ledger-controller/get-my-ledger-report';
import { listMyLedger } from '../../api/fn/ledger-controller/list-my-ledger';
import { reopenMyLedgerLot } from '../../api/fn/ledger-controller/reopen-my-ledger-lot';
import { sellMyLedgerLot } from '../../api/fn/ledger-controller/sell-my-ledger-lot';
import { updateMyLedgerLot } from '../../api/fn/ledger-controller/update-my-ledger-lot';
import { addToShopLedger } from '../../api/fn/shop-ledger-controller/add-to-shop-ledger';
import { deleteShopLedgerLot } from '../../api/fn/shop-ledger-controller/delete-shop-ledger-lot';
import { getShopLedgerStats } from '../../api/fn/shop-ledger-controller/get-shop-ledger-stats';
import { getShopLedgerReport } from '../../api/fn/shop-ledger-controller/get-shop-ledger-report';
import { listShopLedger } from '../../api/fn/shop-ledger-controller/list-shop-ledger';
import { reopenShopLedgerLot } from '../../api/fn/shop-ledger-controller/reopen-shop-ledger-lot';
import { sellShopLedgerLot } from '../../api/fn/shop-ledger-controller/sell-shop-ledger-lot';
import { updateShopLedgerLot } from '../../api/fn/shop-ledger-controller/update-shop-ledger-lot';
import { LedgerLotRequest } from '../../api/models/ledger-lot-request';
import { LedgerSaleRequest } from '../../api/models/ledger-sale-request';

export interface LotsQuery {
  sold?: boolean;
  hobby?: string;
  q?: string;
  year?: number;
  page: number;
  size: number;
}

export interface StatsQuery {
  hobby?: string;
  year?: number;
  currency?: string;
}

/** Las cuentas de una persona ({@code shopId} null) o de una tienda, con las mismas acciones. */
export class LedgerStore {
  constructor(
    private readonly api: Api,
    readonly shopId: string | null,
  ) {}

  lots(q: LotsQuery) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(listShopLedger, { ...q, shopId })
      : this.api.invoke(listMyLedger, q);
  }

  stats(q: StatsQuery) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(getShopLedgerStats, { ...q, shopId })
      : this.api.invoke(getMyLedgerStats, q);
  }

  /** El balance de unos días (aaaa-mm-dd). */
  report(q: { from: string; to: string; hobby?: string; currency?: string }) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(getShopLedgerReport, { ...q, shopId })
      : this.api.invoke(getMyLedgerReport, q);
  }

  save(id: string | null, body: LedgerLotRequest) {
    const shopId = this.shopId;
    if (id) {
      return shopId
        ? this.api.invoke(updateShopLedgerLot, { shopId, id, body })
        : this.api.invoke(updateMyLedgerLot, { id, body });
    }
    return shopId
      ? this.api.invoke(addToShopLedger, { shopId, body })
      : this.api.invoke(addToMyLedger, { body });
  }

  sell(id: string, body: LedgerSaleRequest) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(sellShopLedgerLot, { shopId, id, body })
      : this.api.invoke(sellMyLedgerLot, { id, body });
  }

  reopen(id: string) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(reopenShopLedgerLot, { shopId, id })
      : this.api.invoke(reopenMyLedgerLot, { id });
  }

  delete(id: string) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(deleteShopLedgerLot, { shopId, id })
      : this.api.invoke(deleteMyLedgerLot, { id });
  }
}
