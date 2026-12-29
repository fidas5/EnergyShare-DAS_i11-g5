import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Sun, PlugZap, Leaf, ArrowUpRight, MapPin, ArrowRight, Plus, CalendarDays } from 'lucide-react'
import { day, fmt, useData, house, date } from './data'
import { session } from './api'
import { State, Empty } from './ui'
import { readingForm } from './forms'

const metrics = [
  ['Production solaire', Sun, 'productionKwh', 'gold'],
  ['Consommation', PlugZap, 'consumptionKwh', 'blue'],
  ['Surplus énergétique', Leaf, 'surplusKwh', 'green'],
]
function curve(points) {
  return points
    .map(([x, y], i) => {
      if (!i) return 'M' + x + ' ' + y
      const [a, b] = points[i - 1],
        mid = (x + a) / 2
      return 'C' + mid + ' ' + b + ' ' + mid + ' ' + y + ' ' + x + ' ' + y
    })
    .join(' ')
}
function Spark({ values, color }) {
  if (values.length < 2) return null
  const low = Math.min(...values),
    range = Math.max(...values) - low || 1
  const line = curve(
    values.map((v, i) => [(i * 100) / (values.length - 1), 36 - (30 * (v - low)) / range]),
  )
  return (
    <svg className="spark" viewBox="0 0 100 46" aria-hidden="true">
      <defs>
        <linearGradient id={color} x2="0" y2="1">
          <stop stopColor="currentColor" stopOpacity=".24" />
          <stop offset="1" stopColor="currentColor" stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={line + 'V46H0Z'} fill={'url(#' + color + ')'} />
      <path d={line} fill="none" stroke="currentColor" strokeWidth="2.6" />
    </svg>
  )
}
function Chart({ rows }) {
  const [span, choose] = useState(7)
  const [hover, set] = useState(null)
  const days = Array.from({ length: span }, (_, i) => day(i - span + 1))
  const list = days.map((d) => rows.find((r) => r.readingDate === d))
  const top =
    Math.ceil(
      Math.max(1, ...list.flatMap((r) => (r ? [r.productionKwh, r.consumptionKwh] : []))) / 4 / 2,
    ) * 8
  const x = (i) => 38 + (540 * i) / (span - 1)
  const y = (v) => 197 - (178 * v) / top
  const active = list[hover]
  return (
    <section className="panel chart">
      <div className="row">
        <h2>Flux d’énergie</h2>
        <select
          aria-label="Période du graphique"
          value={span}
          onChange={(e) => {
            set(null)
            choose(+e.target.value)
          }}
        >
          <option value="7">7 derniers jours</option>
          <option value="30">30 derniers jours</option>
        </select>
      </div>
      <div className="legend">
        <span>Production</span>
        <span>Consommation</span>
        <small>kWh</small>
      </div>
      {!list.some(Boolean) ? (
        <Empty>Aucun relevé sur cette période.</Empty>
      ) : (
        <div className="plot">
          <svg
            viewBox="0 0 600 235"
            role="img"
            aria-label="Production et consommation par jour en kWh"
            onPointerLeave={() => set(null)}
          >
            {[0, 1, 2, 3, 4].map((i) => (
              <g key={i}>
                <text x="0" y={y((i * top) / 4) + 5}>
                  {fmt((i * top) / 4)}
                </text>
                <path stroke="#dde7e5" strokeDasharray="4 5" d={'M38 ' + y((i * top) / 4) + 'H578'} />
              </g>
            ))}
            {days.map(
              (d, i) =>
                (span === 7 || i % 5 === 0 || i === 29) && (
                  <text key={d} x={x(i)} y="227" textAnchor="middle">
                    {span === 7
                      ? new Date(d + 'T12:00').toLocaleDateString('fr-FR', { weekday: 'short' })
                      : d.slice(-2) + '/' + d.slice(5, 7)}
                  </text>
                ),
            )}
            {['productionKwh', 'consumptionKwh'].map((key, j) => {
              const color = j ? '#f3a437' : '#079777'
              const groups = []
              list.forEach((r, i) => {
                if (r) {
                  if (!list[i - 1]) groups.push([])
                  groups.at(-1).push([x(i), y(r[key])])
                }
              })
              return (
                <g key={key}>
                  <defs>
                    <linearGradient id={key} x2="0" y2="1">
                      <stop stopColor={color} stopOpacity=".19" />
                      <stop offset="1" stopColor={color} stopOpacity="0" />
                    </linearGradient>
                  </defs>
                  {groups.map((g) => (
                    <g key={g[0][0]}>
                      <path d={curve(g) + 'V197H' + g[0][0] + 'Z'} fill={'url(#' + key + ')'} />
                      <path d={curve(g)} stroke={color} fill="none" strokeWidth="3.5" />
                      {g.map(([cx, cy]) => (
                        <circle
                          key={cx}
                          cx={cx}
                          cy={cy}
                          r={span === 7 ? 5 : 3}
                          fill="white"
                          stroke={color}
                          strokeWidth="2.5"
                        />
                      ))}
                    </g>
                  ))}
                </g>
              )
            })}
            {days.map((d, i) => (
              <rect
                key={d}
                x={x(i) - 270 / (span - 1)}
                width={540 / (span - 1)}
                height="213"
                fill="transparent"
                onPointerEnter={() => set(i)}
                onClick={() => set(i)}
              />
            ))}
          </svg>
          {active && (
            <div className="tooltip">
              {date(active.readingDate)} · {fmt(active.productionKwh)} / {fmt(active.consumptionKwh)} kWh
            </div>
          )}
        </div>
      )}
    </section>
  )
}
export default function Dashboard({ version, open }) {
  const id = house(session.id)
  const readings = useData(id ? 'energy/households/' + id + '/readings' : null, version)
  const offers = useData('offers/available', version)
  const profile = useData('users/me', version, true)
  return (
    <>
      <section className="hero">
        <div className="eyebrow">
          <CalendarDays />
          {new Date().toLocaleDateString('fr-FR', {
            weekday: 'long',
            day: 'numeric',
            month: 'long',
            year: 'numeric',
          })}
        </div>
        <h1>{session.preview ? 'Aperçu du foyer' : `Bonjour, ${session.name} !`}</h1>
        <p>Voici un aperçu de votre énergie aujourd’hui.</p>
        {id ? (
          <button
            onClick={() =>
              open(
                readingForm(
                  id,
                  readings.data?.find((r) => r.readingDate === day()),
                ),
              )
            }
          >
            <Plus />
            {readings.data?.some((r) => r.readingDate === day())
              ? 'Mettre à jour le relevé'
              : 'Ajouter un relevé'}
          </button>
        ) : (
          <Link className="btn" to="/profil">
            Voir mon profil
          </Link>
        )}
      </section>
      {profile.data === null && (
        <div className="notice">
          Bienvenue sur EnergyShare ! <Link to="/profil">Compléter mon profil →</Link>
        </div>
      )}
      {!id && (
        <p className="notice">
          Aucun foyer associé à ce compte.{' '}
          {session.admin
            ? 'Ouvrez le suivi du foyer depuis Administration.'
            : 'Contactez votre administrateur.'}
        </p>
      )}
      <State query={readings}>
        {(data) => {
          const rows = (data || [])
            .map((r) => ({ ...r, surplusKwh: Math.max(0, r.productionKwh - r.consumptionKwh) }))
            .sort((a, b) => a.readingDate.localeCompare(b.readingDate))
          const current = rows.find((r) => r.readingDate === day())
          return (
            <>
              <div className="metrics">
                {metrics.map(([label, Icon, key, color]) => (
                  <Link to="/suivi" className={'panel metric ' + color} key={key}>
                    <div className="line">
                      <i>
                        <Icon />
                      </i>
                      {label}
                    </div>
                    <strong>
                      {fmt(current?.[key])} <small>kWh</small>
                    </strong>
                    <Spark
                      values={rows
                        .filter((r) => r.readingDate >= day(-6) && r.readingDate <= day())
                        .map((r) => r[key])}
                      color={color}
                    />
                    <span>{current ? 'Aujourd’hui' : 'Aucun relevé aujourd’hui'}</span>
                  </Link>
                ))}
              </div>
              <div className="lower">
                <Chart rows={rows} />
                <section className="panel offers">
                  <div className="row">
                    <h2>Offres disponibles</h2>
                    <Link aria-label="Explorer le marché" to="/marche">
                      <ArrowUpRight />
                    </Link>
                  </div>
                  <State query={offers}>
                    {(all) => {
                      const list = all.filter((o) => String(o.sellerHouseholdId) !== id).slice(0, 3)
                      return list.length ? (
                        list.map((o) => (
                          <Link key={o.id} to={'/marche?offre=' + o.id} className="offer">
                            <i>
                              <MapPin />
                            </i>
                            <div>
                              <b>{o.zone}</b>
                              <small>{fmt(o.remainingKwh)} kWh disponibles</small>
                            </div>
                            <b>
                              {fmt(o.pricePerKwh)} <small>DT/kWh</small>
                            </b>
                          </Link>
                        ))
                      ) : (
                        <Empty />
                      )
                    }}
                  </State>
                  <Link className="more" to="/marche">
                    Explorer le marché <ArrowRight />
                  </Link>
                </section>
              </div>
            </>
          )
        }}
      </State>
    </>
  )
}
