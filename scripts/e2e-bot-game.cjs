#!/usr/bin/env node
/*
 * Plays a whole game against the computer through the real UI, in headless Chromium.
 * It is the end-to-end smoke test, and the quickest way to get the app into a given state for a screenshot.
 *
 *   node scripts/e2e-bot-game.cjs [--url http://localhost:8081] [--board <curated id>|classic] [--level relaxed|sharp]
 *                                 [--turns N] [--shots dir] [--mobile] [--keep-open-ms N] [--watch] [--drop-at N]
 *                                 [--give-up-at N]
 *
 * --watch starts "Watch a match" (two computers) instead and waits for the result.
 * --drop-at N closes the websocket at our Nth turn: the page has to reconnect and the game go on.
 * --give-up-at N gives up at our Nth turn (through the confirm step) and expects the result card to say so.
 * --turns N stops after N of our own turns (default: play to the end). --shots writes PNGs of the main states.
 * Needs Playwright (preinstalled in Claude cloud sessions; otherwise `npm i -g playwright`).
 * Exit code 0 when the game reached the asked point without a page error.
 */
const { chromium, devices } = require('playwright')
const path = require('path')
const fs = require('fs')

function arg (name, fallback) {
  const i = process.argv.indexOf('--' + name)
  if (i < 0) return fallback
  const v = process.argv[i + 1]
  return v === undefined || v.startsWith('--') ? true : v
}

const url = arg('url', 'http://localhost:8081')
const board = arg('board', 'classic')
const level = arg('level', 'relaxed')
const maxTurns = Number(arg('turns', 100000))
const shots = arg('shots', null)
const mobile = !!arg('mobile', false)
const dropAt = Number(arg('drop-at', 0))
const giveUpAt = Number(arg('give-up-at', 0))
const timeoutMs = Number(arg('timeout-ms', 8 * 60 * 1000))

async function main () {
  const browser = await chromium.launch()
  const context = await browser.newContext(mobile
    ? { ...devices['iPhone 13'] }
    : { viewport: { width: 1440, height: 900 }, deviceScaleFactor: shots ? 2 : 1 })
  const page = await context.newPage()
  const errors = []
  page.on('pageerror', e => errors.push(String(e)))
  const shot = async name => {
    if (!shots) return
    fs.mkdirSync(shots, { recursive: true })
    await page.screenshot({ path: path.join(shots, name + '.png') })
  }

  // keep track of the page's sockets so that --drop-at can cut the connection
  await page.addInitScript(() => {
    window.__sockets = []
    const Native = window.WebSocket
    window.WebSocket = function (...a) { const ws = new Native(...a); window.__sockets.push(ws); return ws }
    window.WebSocket.prototype = Native.prototype
  })
  await page.goto(url)
  if (arg('watch', false)) return watch(page, browser, shot, errors)
  await page.getByRole('button', { name: /Play the computer/ }).click()
  await page.fill('#nameInput', 'Ada')
  await page.locator('.level', { hasText: new RegExp(level, 'i') }).click()
  if (board !== 'classic') {
    await page.waitForSelector('.board-option .train-map')
    const index = await page.evaluate(async id => {
      const gallery = await (await fetch('/api/maps/gallery')).json()
      return gallery.filter(e => e.curated).findIndex(e => e.id === id)
    }, board)
    if (index < 0) throw new Error('Unknown curated board ' + board)
    await page.locator('.board-option').nth(index + 1).click()
  }
  await shot('01-lobby')
  await page.click('#send')

  // initial tickets: keep the first three
  await page.waitForSelector('.selector .itemChoice', { timeout: 30000 })
  await shot('02-tickets')
  const choices = page.locator('.selector .itemChoice')
  for (let i = 0; i < 3; i++) await choices.nth(i).click()
  await page.click('.selector .confirmer')

  const started = Date.now()
  let turns = 0
  let shotMid = false
  const hints = []
  const over = () => page.locator('.game-over').count().then(n => n > 0)
  const myTurn = async () => (await page.locator('.game.ownturn').count()) > 0 &&
    (await page.locator('.cards-pile').isEnabled().catch(() => false))

  while (turns < maxTurns && !(await over())) {
    if (Date.now() - started > timeoutMs) { await shot('99-timeout'); throw new Error(`Timed out after ${turns} turns`) }
    if (await page.locator('.selector .itemChoice').count()) {
      // a payment choice, a tunnel surcharge or new tickets: take the first option
      await page.locator('.selector .itemChoice').first().click()
      await page.click('.selector .confirmer')
      continue
    }
    if (!(await myTurn())) { await page.waitForTimeout(60); continue }
    turns++
    if (turns === dropAt) {
      await page.evaluate(() => window.__sockets.forEach(ws => ws.close()))
      await page.waitForSelector('.conn-banner', { timeout: 5000 })
      await shot('05-reconnecting')
      await page.waitForSelector('.conn-banner', { state: 'detached', timeout: 15000 })
      continue
    }
    if (turns === giveUpAt) {
      await page.click('.give-up-link')
      await shot('06-give-up-confirm')
      await page.locator('.give-up').getByRole('button', { name: 'Give up' }).click()
      await page.waitForSelector('.game-over', { timeout: 10000 })
      const title = await page.locator('#go-title').innerText()
      if (title !== 'You gave up') throw new Error('Expected "You gave up" on the result card, got ' + title)
      break
    }
    if (!shotMid && turns === 12) {
      shotMid = true
      await shot('03-midgame')
      if (await page.locator('.hint-btn').count()) {
        await page.click('.hint-btn')
        await page.waitForSelector('.hint-toast', { timeout: 5000 })
        hints.push(await page.locator('.hint-toast').innerText())
        await page.locator('.tickets-container .ticket').first().hover().catch(() => {})
        await shot('03b-hint')
      }
    }
    // Try to build: click the routes we can pay for, longest first (the UI ignores clicks on routes we cannot claim).
    let claimed = false
    if (turns % 2 === 0) {
      const before = await routesOwned(page)
      const targets = await claimTargets(page)
      for (const t of targets) {
        await t.click({ force: true, timeout: 1500 }).catch(() => {}) // the list goes stale as soon as a move lands
        if (await page.locator('.selector .itemChoice').count()) {
          await page.locator('.selector .itemChoice').first().click({ timeout: 3000 }).catch(() => {})
          await page.click('.selector .confirmer', { timeout: 3000 }).catch(() => {})
        }
        await page.waitForTimeout(80)
        if ((await page.locator('.selector .itemChoice').count()) || (await routesOwned(page)) !== before || !(await myTurn())) { claimed = true; break }
      }
    }
    if (claimed) continue
    // Otherwise draw two cards from the deck.
    await page.click('.cards-pile', { timeout: 3000 }).catch(() => {})
    await page.waitForTimeout(80)
    if (await myTurn()) await page.click('.cards-pile', { timeout: 3000 }).catch(() => {})
    await page.waitForTimeout(80)
  }

  const finished = await over()
  if (finished) { await page.waitForTimeout(600); await shot('04-result') }
  const result = finished ? await page.locator('.game-over-card').innerText() : `stopped after ${turns} turns`
  console.log(JSON.stringify({ finished, turns, seconds: Math.round((Date.now() - started) / 1000), result, hints, errors }, null, 2))
  const keep = Number(arg('keep-open-ms', 0))
  if (keep) await page.waitForTimeout(keep)
  await browser.close()
  process.exit(errors.length || (maxTurns === 100000 && !finished) ? 1 : 0)
}

/** Watches a fast match between two computer players until the result card shows. */
async function watch (page, browser, shot, errors) {
  await page.getByRole('button', { name: /Watch a match/ }).click()
  await shot('w1-setup')
  await page.click('#send')
  await page.waitForSelector('.game', { timeout: 30000 })
  const started = Date.now()
  await page.waitForTimeout(Number(arg('watch-shot-ms', 4000)))
  await shot('w2-watching')
  await page.waitForSelector('.game-over', { timeout: timeoutMs })
  await page.waitForTimeout(600)
  await shot('w3-result')
  const result = await page.locator('.game-over-card').innerText()
  const selectors = await page.locator('.selector').count()
  console.log(JSON.stringify({ finished: true, seconds: Math.round((Date.now() - started) / 1000), result, selectors, errors }, null, 2))
  await browser.close()
  process.exit(errors.length || selectors ? 1 : 0)
}

/** Number of routes drawn in our color, a cheap way to see that a claim went through. */
async function routesOwned (page) {
  return page.evaluate(() => document.querySelectorAll('.train-map rect[fill="#ec407a"], .train-map rect[fill="#26c6da"], .chunk[style*="rgb(236, 64, 122)"], .chunk[style*="rgb(38, 198, 218)"]').length)
}

/** Clickable route elements, shuffled so we do not always fight for the same corner of the board. */
async function claimTargets (page) {
  const generated = await page.locator('.train-map g.route.clickable').count()
  const all = generated
    ? await page.locator('.train-map g.route.clickable').all()
    : await page.locator('#board-game .route').all()
  const picks = all.map(l => ({ l, k: Math.random() })).sort((a, b) => a.k - b.k).slice(0, 25).map(x => x.l)
  return generated ? picks : picks.map(l => l.locator('.chunk').first())
}

main().catch(e => { console.error(e); process.exit(1) })
