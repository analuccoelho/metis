import assert from 'node:assert/strict';
import test from 'node:test';
import { estimateCredit } from '../src/main/resources/web/conta/credit.mjs';

const scenario = {
  principal: 200_000, term: 12, monthlyRate: 2, income: 368_333.33,
  costs: 267_500, reserve: 15_000, revenueDrop: 15,
};

test('parcelas Price e total para R$ 2.000 em 12 meses a 2% ao mês', () => {
  const estimate = estimateCredit(scenario);
  assert.equal(estimate.installment, 18912);
  assert.equal(estimate.total, 226943);
  assert.equal(estimate.interest, 26943);
  assert.equal(estimate.fits, true);
});

test('zero juros, arredondamento e teste adverso', () => {
  const zero = estimateCredit({ ...scenario, monthlyRate: 0 });
  assert.equal(zero.installment, 16667);
  assert.equal(zero.total, 200000);
  assert.equal(zero.yearlyRate, 0);
  const stress = estimateCredit({ ...scenario, revenueDrop: 55 });
  assert.ok(stress.base > 0);
  assert.ok(stress.stressed < 0);
  assert.equal(stress.fits, false);
});
