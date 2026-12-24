/** Lo cobrado y, si se sabe, a qué porcentaje de su valor (ADR-295). */
export interface Sold {
  amount: string;
  percent: number | null;
}

export function soldKey(sold: Sold): string {
  return sold.percent === null ? 'fairSale.saved' : 'deal.sell.saved';
}

export function soldParams(sold: Sold): Record<string, string> {
  return { amount: sold.amount, percent: String(sold.percent) };
}
