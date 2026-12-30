import { expect, test } from '@playwright/test';
import { seedProfile } from './fixtures';

test('weekday menu logs a standard portion and survives reload', async ({ page }) => {
  await seedProfile(page);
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
