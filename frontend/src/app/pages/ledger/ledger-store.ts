import { Api } from '../../api/api';
import { addToMyLedger } from '../../api/fn/ledger-controller/add-to-my-ledger';
import { deleteMyLedgerLot } from '../../api/fn/ledger-controller/delete-my-ledger-lot';
import { countMyLedgerByHobby } from '../../api/fn/ledger-controller/count-my-ledger-by-hobby';
import { getMyLedgerStats } from '../../api/fn/ledger-controller/get-my-ledger-stats';
import { getMyLedgerReport } from '../../api/fn/ledger-controller/get-my-ledger-report';
import { getMyLedgerWorth } from '../../api/fn/ledger-controller/get-my-ledger-worth';
import { listMyLedger } from '../../api/fn/ledger-controller/list-my-ledger';
import { reopenMyLedgerLot } from '../../api/fn/ledger-controller/reopen-my-ledger-lot';
import { sellMyLedgerLot } from '../../api/fn/ledger-controller/sell-my-ledger-lot';
import { updateMyLedgerLot } from '../../api/fn/ledger-controller/update-my-ledger-lot';
import { addToShopLedger } from '../../api/fn/shop-ledger-controller/add-to-shop-ledger';
import { deleteShopLedgerLot } from '../../api/fn/shop-ledger-controller/delete-shop-ledger-lot';
import { countShopLedgerByHobby } from '../../api/fn/shop-ledger-controller/count-shop-ledger-by-hobby';
import { getShopLedgerStats } from '../../api/fn/shop-ledger-controller/get-shop-ledger-stats';
import { getShopLedgerReport } from '../../api/fn/shop-ledger-controller/get-shop-ledger-report';
import { getShopLedgerWorth } from '../../api/fn/shop-ledger-controller/get-shop-ledger-worth';
import { listShopLedger } from '../../api/fn/shop-ledger-controller/list-shop-ledger';
import { reopenShopLedgerLot } from '../../api/fn/shop-ledger-controller/reopen-shop-ledger-lot';
import { sellShopLedgerLot } from '../../api/fn/shop-ledger-controller/sell-shop-ledger-lot';
import { updateShopLedgerLot } from '../../api/fn/shop-ledger-controller/update-shop-ledger-lot';
import { addMyLedgerPurchase } from '../../api/fn/ledger-controller/add-my-ledger-purchase';
import { addMyLedgerTrade } from '../../api/fn/ledger-controller/add-my-ledger-trade';
import { updateMyLedgerTrade } from '../../api/fn/ledger-controller/update-my-ledger-trade';
import { deleteMyLedgerTrade } from '../../api/fn/ledger-controller/delete-my-ledger-trade';
import { getMyLedgerTradeStats } from '../../api/fn/ledger-controller/get-my-ledger-trade-stats';
import { getMyLedgerTradeHistory } from '../../api/fn/ledger-controller/get-my-ledger-trade-history';
import { listMyLedgerTrades } from '../../api/fn/ledger-controller/list-my-ledger-trades';
import { addShopLedgerPurchase } from '../../api/fn/shop-ledger-controller/add-shop-ledger-purchase';
import { addShopLedgerTrade } from '../../api/fn/shop-ledger-controller/add-shop-ledger-trade';
import { updateShopLedgerTrade } from '../../api/fn/shop-ledger-controller/update-shop-ledger-trade';
import { deleteShopLedgerTrade } from '../../api/fn/shop-ledger-controller/delete-shop-ledger-trade';
import { getShopLedgerTradeStats } from '../../api/fn/shop-ledger-controller/get-shop-ledger-trade-stats';
import { getShopLedgerTradeHistory } from '../../api/fn/shop-ledger-controller/get-shop-ledger-trade-history';
import { listShopLedgerTrades } from '../../api/fn/shop-ledger-controller/list-shop-ledger-trades';
import { linkMyLedger } from '../../api/fn/ledger-controller/link-my-ledger';
import { linkShopLedger } from '../../api/fn/shop-ledger-controller/link-shop-ledger';
import { LedgerLinkRequest } from '../../api/models/ledger-link-request';
import { LedgerLotRequest } from '../../api/models/ledger-lot-request';
import { LedgerPurchaseRequest } from '../../api/models/ledger-purchase-request';
import { LedgerSaleRequest } from '../../api/models/ledger-sale-request';
import { LedgerTradeRequest } from '../../api/models/ledger-trade-request';

export interface LotsQuery {
  sold?: boolean;
  hobby?: string;
  q?: string;
  year?: number;
  /** Solo lo de una compra conjunta. */
  purchase?: string;
  /** Solo lo que no está en el catálogo. */
  unlinked?: boolean;
  page: number;
  size: number;
}

export interface TradesQuery {
  hobby?: string;
  q?: string;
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

  /** Cuántas compras (o intercambios) hay de cada hobby, para elegir uno (ADR-297). */
  hobbies(trades = false) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(countShopLedgerByHobby, { shopId, trades })
      : this.api.invoke(countMyLedgerByHobby, { trades });
  }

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

  /** Lo pagado y lo que valía lo que se tenía por vender, día a día. */
  worth(q: { hobby?: string; currency?: string }) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(getShopLedgerWorth, { ...q, shopId })
      : this.api.invoke(getMyLedgerWorth, q);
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

  /** Una compra conjunta, ya repartida (ADR-204). */
  purchase(body: LedgerPurchaseRequest) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(addShopLedgerPurchase, { shopId, body })
      : this.api.invoke(addMyLedgerPurchase, { body });
  }

  /** Relaciona con el catálogo lo que se apuntó con ese nombre (ADR-355). */
  link(body: LedgerLinkRequest) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(linkShopLedger, { shopId, body })
      : this.api.invoke(linkMyLedger, { body });
  }

  /** Los intercambios (ADR-203). */
  trades(q: TradesQuery) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(listShopLedgerTrades, { ...q, shopId })
      : this.api.invoke(listMyLedgerTrades, q);
  }

  tradeStats(hobby?: string) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(getShopLedgerTradeStats, { shopId, hobby })
      : this.api.invoke(getMyLedgerTradeStats, { hobby });
  }

  tradeHistory(id: string) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(getShopLedgerTradeHistory, { shopId, id })
      : this.api.invoke(getMyLedgerTradeHistory, { id });
  }

  deleteTrade(id: string) {
    const shopId = this.shopId;
    return shopId
      ? this.api.invoke(deleteShopLedgerTrade, { shopId, id })
      : this.api.invoke(deleteMyLedgerTrade, { id });
  }

  saveTrade(id: string | null, body: LedgerTradeRequest) {
    const shopId = this.shopId;
    if (id) {
      return shopId
        ? this.api.invoke(updateShopLedgerTrade, { shopId, id, body })
        : this.api.invoke(updateMyLedgerTrade, { id, body });
    }
    return shopId
      ? this.api.invoke(addShopLedgerTrade, { shopId, body })
      : this.api.invoke(addMyLedgerTrade, { body });
  }
}
