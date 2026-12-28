import { expect, test } from '@playwright/test';

test('weekday menu logs a standard portion and survives reload', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Log food' }).click();
  const dialog = page.getByRole('dialog', { name: 'Log food' });
  await dialog.getByRole('button', { name: 'Mess menu', exact: true }).click();
  await dialog.getByText('Edit weekday menu').click();
  await dialog.getByLabel('Find a menu dish').fill('Idli (Steamed)');
  await dialog.getByRole('button', { name: /Idli \(Steamed\).*Add/ }).click();
  await dialog.getByRole('checkbox').check();
  await dialog.getByRole('button', { name: 'Log selected portions' }).click();
  await expect(dialog).toBeHidden();
  await page.reload();
  await page.getByRole('button', { name: 'Log', exact: true }).click();
  await expect(page.getByText('Idli (Steamed)', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Log food' }).click();
  await dialog.getByRole('button', { name: 'Mess menu', exact: true }).click();
  await expect(dialog.getByRole('checkbox')).toHaveCount(1);
});

test('editable prices rank by protein cost and persist', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Log food' }).click();
  const dialog = page.getByRole('dialog', { name: 'Log food' });
  await dialog.getByRole('button', { name: 'Cheapest protein' }).click();
  await dialog.getByLabel('Search prices').fill('Idli (Steamed)');
  await dialog.getByLabel('Price per 100g for Idli (Steamed)').fill('24');
  await dialog.getByLabel('Search prices').click();
  await expect(dialog.getByText('?5.00 / g protein')).toBeVisible();
  await page.reload();
  await page.getByRole('button', { name: 'Log food' }).click();
  await dialog.getByRole('button', { name: 'Cheapest protein' }).click();
  await dialog.getByLabel('Search prices').fill('Idli (Steamed)');
  await expect(dialog.getByText('?5.00 / g protein')).toBeVisible();
});
