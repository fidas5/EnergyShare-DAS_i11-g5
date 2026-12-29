import { test, expect } from '@playwright/test'
import { Buffer } from 'node:buffer'
import { env } from 'node:process'

for (const width of [1440, 390]) {
  test('Navigation et aperçu ' + width, async ({ page }) => {
    const errors = []
    page.on('pageerror', (e) => errors.push(e.message))
    await page.setViewportSize({ width, height: 930 })
    await page.goto('/')
    await expect(page.getByRole('heading', { level: 1 })).toContainText('entre voisins')
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    await page.screenshot({ path: 'test-results/landing-' + width + '.png', animations: 'disabled' })
    await page.getByText('Découvrir le projet').click()
    await page.getByRole('button', { name: 'Soir' }).click()
    await expect(page.getByRole('status')).toContainText('besoin')
    await page.getByText('Voir la démo').click()
    await expect(page.getByText('Aperçu du foyer')).toBeVisible()
    await page.evaluate(() => document.fonts.ready)
    await page.screenshot({ path: 'test-results/home-' + width + '.png', fullPage: true })
    await page.getByLabel('Période du graphique').selectOption('30')
    await page.getByText('Mettre à jour le relevé').click()
    await expect(page.getByRole('dialog')).toBeVisible()
    await page.keyboard.press('Escape')
    await page.getByText('Explorer le marché').click()
    await page.getByRole('searchbox').or(page.getByLabel('Rechercher une zone')).fill('Ariana')
    await expect(page.locator('.deal')).toHaveCount(1)
    for (const path of [
      '/profil',
      '/suivi',
      '/suivi?vue=alerts',
      '/marche',
      '/reservations',
      '/transactions',
      '/assistant',
      '/admin',
    ]) {
      await page.goto('/demo' + path)
      await expect(page.locator('main')).toBeVisible()
      expect(await page.evaluate(() => document.documentElement.scrollWidth), path).toBeLessThanOrEqual(
        width,
      )
    }
    await expect(page.getByText('Accès refusé')).toBeVisible()
    expect(errors).toEqual([])
  })
}
test('Redirection vers le client public Keycloak', async ({ page }) => {
  if (!env.LIVE_KC) await page.route('http://localhost:8180/**', (r) => r.fulfill({ body: 'Login' }))
  await page.goto('/')
  await page.getByRole('button', { name: 'Se connecter' }).click()
  await page.waitForURL('http://localhost:8180/**', { timeout: 10000 })
  const params = new URL(page.url()).searchParams
  expect(params.get('client_id')).toBe('energyshare-frontend')
  expect(params.get('code_challenge_method')).toBe('S256')
  if (env.LIVE_KC) await expect(page.locator('#username')).toBeVisible()
})
// Test double for the OIDC provider and the Gateway. No external accounts or writes.
async function signedIn(page, role, respond = () => []) {
  const calls = []
  let nonce
  await page.route('http://localhost:8180/**', async (route) => {
    const url = new URL(route.request().url())
    if (url.pathname.endsWith('/auth')) {
      nonce = url.searchParams.get('nonce')
      return route.fulfill({
        status: 302,
        headers: {
          location: 'http://localhost:5173/#code=sample&state=' + url.searchParams.get('state'),
        },
      })
    }
    const now = Math.floor(Date.now() / 1000)
    const claims = {
      iat: now,
      exp: now + 300,
      sub: 'member',
      nonce,
      given_name: 'Test',
      household_id: role === 'ADMIN' ? undefined : 42,
      realm_access: { roles: role === 'ADMIN' ? ['USER', 'ADMIN'] : [role] },
    }
    const token = ['{}', JSON.stringify(claims), 'demo']
      .map((s) => Buffer.from(s).toString('base64url'))
      .join('.')
    await route.fulfill({
      json: { access_token: token, id_token: token, refresh_token: token },
      headers: {
        'Access-Control-Allow-Origin': 'http://localhost:5173',
        'Access-Control-Allow-Credentials': 'true',
      },
    })
  })
  await page.route('http://localhost:8090/**', async (route) => {
    const r = route.request()
    if (r.method() !== 'OPTIONS') {
      expect(r.headers().authorization).toMatch(/^Bearer /)
      calls.push({ url: new URL(r.url()).pathname, method: r.method(), body: r.postData() })
    }
    const data = r.method() === 'OPTIONS' ? {} : respond(new URL(r.url()).pathname, r.method(), r)
    await route.fulfill({
      status: data === null ? 404 : 200,
      json: data ?? {},
      headers: {
        'Access-Control-Allow-Origin': 'http://localhost:5173',
        'Access-Control-Allow-Headers': 'Authorization,Content-Type',
        'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
      },
    })
  })
  await page.goto('/')
  await page.getByRole('button', { name: 'Se connecter' }).click()
  await expect(page.getByText('Bonjour, Test !')).toBeVisible({ timeout: 7000 })
  return calls
}
test('Session USER et création de relevé', async ({ page }) => {
  const calls = await signedIn(page, 'USER')
  await expect(page.getByText('Administration')).toHaveCount(0)
  await page.getByText('Ajouter un relevé').click()
  await page.getByLabel('Production (kWh)').fill('10')
  await page.getByLabel('Consommation (kWh)').fill('4')
  await page.getByText('Enregistrer').click()
  await expect(page.getByText('Opération réussie')).toBeVisible()
  const saved = calls.find((c) => c.method === 'POST')
  expect(saved.url).toBe('/api/energy/readings')
  expect(JSON.parse(saved.body)).toMatchObject({
    householdId: '42',
    productionKwh: 10,
    consumptionKwh: 4,
  })
})
test('Session ADMIN', async ({ page }) => {
  await signedIn(page, 'ADMIN')
  await page.getByRole('link', { name: 'Administration', exact: true }).click()
  await expect(page.getByText('Ajouter un foyer')).toBeVisible()
})

test('Offre, réservation, transaction et paiement simulé', async ({ page }) => {
  const offer = {
    id: 'offer',
    zone: 'Sousse',
    sellerHouseholdId: '9',
    pricePerKwh: 0.25,
    remainingKwh: 8,
    status: 'ACTIVE',
  }
  const order = {
    id: 'book',
    buyerHouseholdId: '42',
    sellerHouseholdId: '9',
    reservedKwh: 4,
    expiresAt: '2026-12-29T09:41:00',
    status: 'PENDING',
    pricePerKwh: 0.25,
  }
  const transaction = {
    id: 20,
    energyKwh: 4,
    totalAmount: 1,
    createdAt: '2026-12-29T23:12:00Z',
    buyerId: 'member',
    status: 'PENDING_PAYMENT',
  }
  const calls = await signedIn(page, 'USER', (path) => {
    switch (path) {
      case '/api/offers/available':
        return [offer]
      case '/api/reservations/household/42':
        return [order]
      case '/api/transactions':
        return { content: [transaction], totalPages: 1 }
      case '/api/transactions/20/payments':
        transaction.status = 'PAID'
        return { status: 'SUCCESS' }
      default:
        return []
    }
  })
  await page.getByText('Explorer le marché').click()
  await page.getByRole('button', { name: 'Réserver', exact: true }).click()
  await page.getByLabel('Quantité à réserver (kWh)').fill('4')
  await page.getByRole('dialog').getByText('Réserver', { exact: true }).click()
  await expect(page.getByText(/Expire le 29 déc. 2026 · 10:41/)).toBeVisible()
  await page.getByText('Passer au paiement').click()
  await page.getByText('Continuer').click()
  await expect(page.getByText(/30 déc. 2026 · 00:12/)).toBeVisible()
  await page.getByText('Payer', { exact: true }).click()
  await page.getByText('Simuler le paiement').click()
  await expect(page.getByText('Payée')).toBeVisible()
  const writes = calls.filter((c) => c.method === 'POST')
  expect(writes.map((c) => c.url)).toEqual([
    '/api/reservations',
    '/api/transactions',
    '/api/transactions/20/payments',
  ])
  expect(writes.map((c) => JSON.parse(c.body))).toEqual([
    { offerId: 'offer', buyerHouseholdId: '42', reservedKwh: 4, requestId: null },
    { reservationId: 'book' },
    { method: 'WALLET' },
  ])
})
test('Discussion et historique RAG', async ({ page }) => {
  const calls = await signedIn(page, 'USER', (path) => {
    if (path === '/api/ai/chat') return { conversation_id: 12, answer: 'Vos offres' }
    if (path === '/api/ai/conversations') return { conversations: [] }
    if (path === '/api/ai/conversations/12')
      return { pagination: {}, messages: [{ id: 4, role: 'assistant', content: 'Vos offres' }] }
    return []
  })
  await page.getByRole('link', { name: /Assistant IA/ }).click()
  await page.getByPlaceholder('Votre question…').fill('Offres ?')
  await page.getByLabel('Envoyer').click()
  await expect(page.getByText('Vos offres')).toBeVisible()
  expect(JSON.parse(calls.find((c) => c.url === '/api/ai/chat').body)).toEqual({
    question: 'Offres ?',
    lang: 'fr',
  })
})
test('Première connexion et création du profil métier', async ({ page }) => {
  let profile = null
  const calls = await signedIn(page, 'USER', (path, method, r) => {
    if (path === '/api/users/me') return profile
    if (path === '/api/households/me') return { id: 42, name: 'Maison test' }
    if (path === '/api/users' && method === 'POST') {
      profile = { ...r.postDataJSON(), householdId: 42 }
      return profile
    }
    return []
  })
  await page.getByText('Compléter mon profil', { exact: false }).click()
  await expect(page.getByText('Maison test')).toBeVisible()
  await page.getByText('Créer mon profil').click()
  await page.getByLabel('Nom', { exact: true }).fill('Exemple')
  await page.getByLabel('E-mail').fill('test@example.com')
  await page.getByText('Enregistrer').click()
  await expect(page.getByText('test@example.com')).toBeVisible()
  const sent = JSON.parse(calls.find((c) => c.method === 'POST').body)
  expect(sent.role).toBe('MEMBER')
  expect(sent).not.toHaveProperty('householdId')
})

test('Admin sans foyer et filtres globaux en lecture seule', async ({ page }) => {
  const records = ['PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED'].map((status, i) => ({
    status,
    id: 'ref-' + i,
    offerId: 'offre-' + i,
    sellerHouseholdId: '1',
    buyerHouseholdId: String(2 + i),
    reservedKwh: 4,
    pricePerKwh: 0.3,
  }))
  const calls = await signedIn(page, 'ADMIN', (path) => {
    if (path === '/api/users/me') return { firstName: 'Test', role: 'ADMIN', householdId: null }
    if (path === '/api/reservations') return records
    return []
  })
  await expect(page.getByText('Aucun foyer associé', { exact: false })).toHaveCount(0)
  await page.getByRole('link', { name: 'Mon profil', exact: true }).click()
  await expect(page.getByText('Accès administrateur')).toBeVisible()
  await expect(page.getByRole('alert')).toHaveCount(0)
  await page.getByRole('link', { name: 'Toutes les réservations', exact: false }).click()
  await expect(page.getByText('4 sur 4 réservations')).toBeVisible()
  await expect(page.getByText('Foyer 1 → Foyer 2')).toBeVisible()
  await expect(
    page.getByRole('button', { name: /paiement|Annuler|Expirer|Mes achats|Mes ventes/ }),
  ).toHaveCount(0)
  for (const [index, name] of ['En attente', 'Confirmées', 'Annulées', 'Expirées'].entries()) {
    await page.getByRole('button', { name, exact: true }).click()
    await expect(page.getByText('1 sur 4 réservations')).toBeVisible()
    await expect(page.getByText('ref-' + index)).toBeVisible()
  }
  await page.getByRole('button', { name: 'Toutes', exact: true }).click()
  await page.getByRole('searchbox').fill('ref-1')
  await expect(page.getByText('1 sur 4 réservations')).toBeVisible()
  await page.getByRole('searchbox').fill('inconnue')
  await expect(page.getByText('Aucune réservation trouvée.')).toBeVisible()
  expect(calls.map((c) => c.url)).toEqual(['/api/users/me', '/api/reservations'])
})
test('USER ne demande jamais la liste globale', async ({ page }) => {
  const calls = await signedIn(page, 'USER')
  await page.getByRole('link', { name: 'Réservations', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Mes achats' })).toBeVisible()
  await page.getByRole('button', { name: 'Mes ventes' }).click()
  await expect
    .poll(() => calls.filter((c) => c.url.startsWith('/api/reservations')).map((c) => c.url))
    .toEqual(['/api/reservations/household/42', '/api/reservations/seller/42'])
})
