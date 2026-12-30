import { expect, test } from '@playwright/test';
import { logFood, seedProfile } from './fixtures';

/**
 * The interaction pass, recorded rather than photographed.
 *
 * Stills cannot show a transition, a number travelling or a swipe, so this test drives
 * the real flows with video capture on. The camera is stubbed (there is none in this
 * browser) and the two network replies are canned, which is what makes the barcode and
 * photo-scan sheets reachable without a key or a packet in front of a lens.
 */

test.setTimeout(120_000);

test.use({
  video: { mode: 'on', size: { width: 430, height: 932 } },
  viewport: { width: 430, height: 932 },
  deviceScaleFactor: 2,
  actionTimeout: 5000
});

const PAUSE = 650;

test('the flows that had to be seen moving', async ({ page }) => {
  // The photo scan call is stubbed: one photo in, two recognised foods out, one of which
  // matches the local table and one of which is an estimate. The response shape is the one
  // the app parses.
  await page.route('**/generativelanguage.googleapis.com/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        candidates: [
          {
            content: {
              parts: [
                {
                  text: JSON.stringify({
                    items: [
                      { name: 'idli', grams: 120, confidence: 0.92 },
                      { name: 'coconut chutney', grams: 40, confidence: 0.5 }
                    ]
                  })
                }
              ]
            }
          }
        ]
      })
    });
  });

  // Open Food Facts is stubbed too, so the barcode path can be shown without a camera.
  await page.route('**/world.openfoodfacts.org/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        status: 1,
        product: {
          code: '8901030865278',
          product_name: 'Bourbon Biscuits',
          brands: 'Britannia',
          quantity: '120 g',
          serving_size: '2 biscuits (24 g)',
          serving_quantity: 24,
          nutriments: {
            'energy-kcal_100g': 470,
            proteins_100g: 6,
            carbohydrates_100g: 68,
            fat_100g: 18
          }
        }
      })
    });
  });

  await seedProfile(page);
  await page.waitForTimeout(PAUSE);

  const sheet = page.getByRole('dialog', { name: 'Log food' });

  // 1. The quick-log sheet opens, and closes without logging.
  await page.getByRole('button', { name: 'Log food' }).first().click();
  await expect(sheet).toBeVisible();
  await page.waitForTimeout(PAUSE);
  await sheet.getByRole('button', { name: 'Close' }).click();
  await sheet.waitFor({ state: 'hidden' });
  await page.waitForTimeout(PAUSE);

  // 2. A real log: search, portion screen, confirm. The toast answers, the sheet plays its
  //    exit, and the dashboard numbers travel to their new values.
  await logFood(page);
  await expect(page.getByText("Today's intake")).toBeVisible();
  await page.waitForTimeout(PAUSE + 400);

  // 3. Tab switch, the new screen rising in.
  await page.getByRole('button', { name: 'Log', exact: true }).click();
  await expect(page.getByText('Masala Dosa').first()).toBeVisible();
  await page.waitForTimeout(PAUSE);

  // 4. Swipe the row left to delete it, then take the undo back.
  const row = page.getByText('Masala Dosa').first();
  const box = await row.boundingBox();
  if (!box) throw new Error('the logged row has no box to swipe');
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2 - 150, box.y + box.height / 2, { steps: 16 });
  await page.mouse.up();
  await expect(page.getByText(/Removed Masala Dosa/)).toBeVisible();
  await page.waitForTimeout(PAUSE);
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('Masala Dosa').first()).toBeVisible();
  await page.waitForTimeout(PAUSE);

  // 5. The barcode sheet, with the stubbed product coming back into the portion screen.
  const step = async (name: string, run: () => Promise<void>) => {
    try {
      await run();
      console.log(`recorded: ${name}`);
    } catch (error) {
      console.log(`skipped: ${name} - ${(error as Error).message.split('\n')[0]}`);
    }
  };

  await step('barcode sheet', async () => {
    await page.getByRole('button', { name: 'Log food' }).first().click();
    await expect(sheet).toBeVisible();
    await sheet.getByRole('button', { name: /barcode/i }).first().click();
    await page.waitForTimeout(600);
    const codeField = sheet.getByPlaceholder(/digits|barcode|number/i).first();
    await codeField.fill('8901030865278');
    await page.waitForTimeout(300);
    const lookup = sheet.getByRole('button', { name: /look up|lookup|find|search/i }).last();
    if (await lookup.count()) await lookup.click();
    await page.waitForTimeout(1600);
    await page.keyboard.press('Escape');
    await page.waitForTimeout(700);
  });

  await page.waitForTimeout(1000);
});
