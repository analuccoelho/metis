/** Monthly fixed-payment estimate. Amounts are in centavos. */
export function estimateCredit({ principal, term, monthlyRate, income, costs, reserve, revenueDrop }) {
  const rate = monthlyRate / 100;
  const exact = rate === 0 ? principal / term : principal * rate / -Math.expm1(-term * Math.log1p(rate));
  const installment = Math.round(exact);
  const total = Math.round(exact * term);
  const base = Math.round(income - costs - reserve) - installment;
  const stressed = Math.round(income * (1 - revenueDrop / 100) - costs - reserve) - installment;
  return {
    installment,
    total,
    interest: total - principal,
    yearlyRate: (Math.pow(1 + rate, 12) - 1) * 100,
    base,
    stressed,
    fits: base >= 0 && stressed >= 0,
  };
}
