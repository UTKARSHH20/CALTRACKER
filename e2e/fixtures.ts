import type { Page } from '@playwright/test';

/**
 * A clean browser profile lands on the one-time setup screen, so every spec that expects the
 * app itself has to get past it first. This walks the real form - it is the same path a new
 * person takes - and then waits for the dashboard, so a spec never starts from a blank screen.
 */
export async function seedProfile(page: Page): Promise<void> {
  await page.goto('/');

  const male = page.getByRole('button', { name: 'Male', exact: true });
  // isVisible() answers immediately, so wait for the button itself before deciding which
  // screen we are on: the app renders a loading screen first.
  await male.waitFor({ state: 'visible', timeout: 10_000 }).catch(() => undefined);
  if (await male.isVisible().catch(() => false)) {
    await male.click();
    await page.getByRole('spinbutton', { name: 'Age' }).fill('27');
    await page.getByRole('spinbutton', { name: 'Height cm' }).fill('175');
    await page.getByRole('spinbutton', { name: 'Weight kg' }).fill('72');
    await page.getByRole('button', { name: /Moderate/ }).click();
    await page.getByRole('button', { name: /Maintain/ }).click();
    await page.getByRole('button', { name: 'Start tracking' }).click();
  }

  // "Log weight" only exists on the dashboard, and unlike the Log food button it is not
  // duplicated by the mobile-only floating button that is hidden at desktop width.
  await page.getByText('Log weight').first().waitFor({ timeout: 15_000 });
}

/** Logs one food through the real sheet, so a spec can start from a day that has data. */
export async function logFood(page: Page, name = 'Masala Dosa'): Promise<void> {
  await page.getByRole('button', { name: 'Log food' }).first().click();
  const sheet = page.getByRole('dialog', { name: 'Log food' });
  await sheet.getByPlaceholder('Search foods, macros, or brands').fill(name);
  await sheet.getByRole('button', { name: new RegExp(name, 'i') }).first().click();
  await sheet.getByRole('button', { name: /Log \d+ kcal/i }).click();
  await sheet.waitFor({ state: 'hidden' });
}
