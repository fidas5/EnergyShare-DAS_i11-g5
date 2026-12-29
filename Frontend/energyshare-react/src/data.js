import { useState, useEffect } from 'react'
import { api, session, explain } from './api'
export function day(offset = 0) {
  const d = new Date()
  d.setDate(d.getDate() + offset)
  return [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, '0'),
    String(d.getDate()).padStart(2, '0'),
  ].join('-')
}
export const fmt = (n) =>
  n == null ? '—' : Number(n).toLocaleString('fr-FR', { maximumFractionDigits: 3 })
export const date = (d) =>
  d
    ? new Date(d.length === 10 ? d + 'T12:00' : d).toLocaleDateString('fr-FR', {
        day: 'numeric',
        month: 'short',
        year: 'numeric',
      })
    : '—'
export function time(d) {
  if (!d) return '—'
  const value = new Date(d)
  const clock = value.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })
  return date(d) + ' · ' + clock
}
// The Docker Marketplace emits its server-generated LocalDateTime in UTC.
// Listing windows, in contrast, are local times entered by the household.
export function expiryTime(d) {
  return time(/(?:Z|[+-]\d{2}:\d{2})$/i.test(d) ? d : d + 'Z')
}
export const house = (sessionId) => sessionId || (session.preview ? '1' : null)
const readings = Array.from({ length: 30 }, (_, i) => ({
  id: i,
  readingDate: day(i - 29),
  productionKwh: [14, 17, 15, 22, 20, 26, 19, 18, 24, 22, 28, 25, 30, 26, 24.8][i % 15],
  consumptionKwh: [9, 8, 11, 10, 13, 12, 14, 10, 15, 12, 16, 14, 17, 12, 14.2][i % 15],
}))
const offers = ['La Marsa', 'Carthage', 'Ariana', 'Tunis', 'Le Bardo'].map((zone, i) => ({
  id: i + 1,
  zone,
  sellerHouseholdId: String(i + 3),
  pricePerKwh: [0.32, 0.28, 0.35, 0.29, 0.3][i],
  quantityKwh: 8 + i,
  remainingKwh: [8, 5, 10, 7, 12][i],
  status: 'ACTIVE',
  startTime: day(1) + 'T08:00',
  endTime: day(1) + 'T18:00',
}))
const preview = {
  'users/me': { householdId: 1 },
  'households/me': {
    name: 'Foyer démo',
    city: 'Tunis',
    governorate: 'Tunis',
    participationStatus: 'ACTIVE',
    willingToShareSurplus: true,
  },
  'energy/households/1/readings': readings,
  'energy/households/1/balances': [
    {
      id: 1,
      periodStart: day(-1),
      periodEnd: day(-1),
      totalProductionKwh: 26,
      totalConsumptionKwh: 12,
      surplusKwh: 14,
    },
  ],
  'energy/households/1/alerts': [
    {
      id: 1,
      alertType: 'Surplus',
      message: 'Votre production dépasse votre consommation.',
      severity: 'INFO',
      status: 'UNREAD',
    },
  ],
  'offers/available': offers,
  'offers/household/1': [{ ...offers[0], sellerHouseholdId: '1', zone: 'Tunis' }],
  'requests/available': [
    {
      id: 4,
      buyerHouseholdId: '3',
      zone: 'Ariana',
      requestedKwh: 10,
      reservedKwh: 2,
      maxPrice: 0.35,
      status: 'OPEN',
      startTime: offers[0].startTime,
      endTime: offers[0].endTime,
    },
  ],
  'reservations/household/1': [
    {
      id: 2,
      sellerHouseholdId: '3',
      buyerHouseholdId: '1',
      reservedKwh: 5,
      pricePerKwh: 0.32,
      status: 'CONFIRMED',
    },
  ],
  transactions: {
    content: [
      {
        id: 1,
        energyKwh: 5,
        totalAmount: 1.6,
        status: 'COMPLETED',
        createdAt: day(-1),
        buyerHouseholdId: 1,
        sellerHouseholdId: 3,
      },
    ],
    totalPages: 1,
  },
  'ai/conversations': { conversations: [] },
}
export function useData(path, version = 0, optional = false) {
  const [result, set] = useState({})
  const key = path + '#' + version
  useEffect(() => {
    if (!path || session.preview) return
    const abort = new AbortController()
    api(path, 'get', undefined, abort.signal)
      .then((data) => {
        if (!abort.signal.aborted) set({ key, data })
      })
      .catch((e) => {
        if (!abort.signal.aborted)
          set(optional && e.response?.status === 404 ? { key, data: null } : { key, error: explain(e) })
      })
    return () => abort.abort()
  }, [key, path, optional])
  if (!path) return { data: null }
  if (session.preview) return { data: preview[path.split('?')[0]] ?? [] }
  return key === result.key ? result : { loading: true }
}
