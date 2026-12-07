// The travel log: finished games and the last lobby settings, kept in this browser only (localStorage).
const LOG = 'tchutchu.travelLog'
const SETUP = 'tchutchu.lastSetup'
const MAX = 200

function read (key, fallback) {
  try { return JSON.parse(localStorage.getItem(key)) ?? fallback } catch (e) { return fallback }
}
function write (key, value) {
  try { localStorage.setItem(key, JSON.stringify(value)) } catch (e) { /* private mode or full: the log is a nicety */ }
}

export const readLog = () => read(LOG, [])
export const clearLog = () => write(LOG, [])
export const lastSetup = () => read(SETUP, null)
export const saveSetup = setup => write(SETUP, setup)

/** entry: { at, board, opponent, level, mine, theirs, won, draw, done, tickets, trail } */
export function record (entry) {
  const log = readLog()
  log.push(entry)
  write(LOG, log.slice(-MAX))
}

export const STAMPS = [
  { id: 'first', name: 'First arrival', how: 'Finish a game', test: l => l.length >= 1 },
  { id: 'win', name: 'Green signal', how: 'Win a game', test: l => l.some(g => g.won) },
  { id: 'sharp', name: 'Sharp enough', how: 'Beat the Sharp computer', test: l => l.some(g => g.won && g.level === 'sharp') },
  { id: 'expert', name: 'Station master', how: 'Beat the Expert computer', test: l => l.some(g => g.won && g.level === 'expert') },
  { id: 'tickets', name: 'On time', how: 'Finish every ticket you kept (at least 4)', test: l => l.some(g => g.tickets >= 4 && g.done === g.tickets) },
  { id: 'century', name: 'Century', how: 'Score 100 points or more', test: l => l.some(g => g.mine >= 100) },
  { id: 'trail', name: 'Long haul', how: 'Build a trail of 30 cars or more', test: l => l.some(g => g.trail >= 30) },
  { id: 'boards', name: 'Interrail', how: 'Finish games on 4 different boards', test: l => new Set(l.map(g => g.board)).size >= 4 },
  { id: 'streak', name: 'Express', how: 'Win 3 games in a row', test: l => streaks(l).best >= 3 }
]

function streaks (log) {
  let best = 0; let run = 0
  for (const g of log) { run = g.won ? run + 1 : 0; best = Math.max(best, run) }
  return { best, current: run }
}

export function stats (log) {
  const wins = log.filter(g => g.won).length
  const vs = ['relaxed', 'sharp', 'expert'].map(level => {
    const games = log.filter(g => g.level === level)
    return { level, games: games.length, wins: games.filter(g => g.won).length }
  }).filter(v => v.games > 0)
  return {
    games: log.length,
    wins,
    best: log.reduce((m, g) => Math.max(m, g.mine), 0),
    ticketsDone: log.reduce((n, g) => n + g.done, 0),
    ticketsKept: log.reduce((n, g) => n + g.tickets, 0),
    streak: streaks(log),
    vs,
    stamps: STAMPS.map(s => ({ ...s, earned: s.test(log) }))
  }
}
