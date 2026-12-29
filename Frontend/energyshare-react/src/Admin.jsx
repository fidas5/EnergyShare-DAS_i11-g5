import { useState } from 'react'
import { Link } from 'react-router-dom'
import { House, CalendarCheck2, ArrowRightLeft, ArrowRight } from 'lucide-react'
import { session } from './api'
import { fmt, useData, expiryTime } from './data'
import { Head, State, Empty, Status, Tabs } from './ui'

const views = [
  ['/admin', House, 'Administration', 'Foyers, utilisateurs et installations solaires'],
  ['/reservations', CalendarCheck2, 'Réservations', 'Achats et ventes de tous les foyers'],
  ['/transactions', ArrowRightLeft, 'Transactions', 'Paiements, finalisation et reçus'],
]

export function AdminDashboard() {
  return (
    <>
      <section className="hero">
        <div className="eyebrow">Administration · EnergyShare</div>
        <h1>Bonjour, {session.name} !</h1>
        <p>Supervisez les échanges de tous les foyers.</p>
        <Link className="btn" to="/reservations">
          Toutes les réservations <ArrowRight />
        </Link>
      </section>
      <div className="metrics">
        {views.map(([path, Icon, title, description]) => (
          <Link className="panel metric green" key={path} to={path}>
            <div className="line">
              <i>
                <Icon />
              </i>
              {title}
            </div>
            <p>{description}</p>
          </Link>
        ))}
      </div>
    </>
  )
}

const states = {
  ALL: 'Toutes',
  PENDING: 'En attente',
  CONFIRMED: 'Confirmées',
  CANCELLED: 'Annulées',
  EXPIRED: 'Expirées',
}

export function AdminReservations({ version }) {
  const query = useData('reservations', version)
  const [filter, setFilter] = useState('ALL')
  const [search, setSearch] = useState('')
  return (
    <>
      <Head title="Toutes les réservations" sub="Achats et ventes de tous les foyers · Consultation" />
      <Tabs items={states} value={filter} onChange={setFilter} />
      <input
        type="search"
        className="search"
        aria-label="Rechercher une réservation ou un foyer"
        placeholder="N° de foyer ou référence…"
        value={search}
        onChange={(e) => setSearch(e.target.value)}
      />
      <State query={query}>
        {(rows) => {
          const term = search.trim().toLowerCase()
          const matches = rows
            .filter(
              (r) =>
                (filter === 'ALL' || r.status === filter) &&
                (!term ||
                  [r.sellerHouseholdId, r.buyerHouseholdId].some((id) => String(id) === term) ||
                  [r.id, r.offerId, r.requestId].some(
                    (id) => id && String(id).toLowerCase().includes(term),
                  )),
            )
            .sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''))
          return (
            <>
              <p aria-live="polite">
                {matches.length} sur {rows.length} réservations
              </p>
              {!matches.length ? (
                <Empty>Aucune réservation trouvée.</Empty>
              ) : (
                <div className="cards">
                  {matches.map((r) => (
                    <section key={r.id} className="panel deal">
                      <div className="head">
                        <b>
                          Foyer {r.sellerHouseholdId} → Foyer {r.buyerHouseholdId}
                        </b>
                        <Status value={r.status} />
                      </div>
                      <h2>
                        {fmt(r.reservedKwh)} kWh · {fmt(r.reservedKwh * r.pricePerKwh)} DT
                      </h2>
                      <dl>
                        <div>
                          <dt>Prix par kWh</dt>
                          <dd>{fmt(r.pricePerKwh)} DT</dd>
                        </div>
                        {r.createdAt && (
                          <div>
                            <dt>Création</dt>
                            <dd>{expiryTime(r.createdAt)}</dd>
                          </div>
                        )}
                        {r.status === 'PENDING' && r.expiresAt && (
                          <div>
                            <dt>Expiration</dt>
                            <dd>{expiryTime(r.expiresAt)}</dd>
                          </div>
                        )}
                        <div>
                          <dt>Réservation</dt>
                          <dd>{r.id}</dd>
                        </div>
                        <div>
                          <dt>Offre</dt>
                          <dd>{r.offerId}</dd>
                        </div>
                        {r.requestId && (
                          <div>
                            <dt>Demande</dt>
                            <dd>{r.requestId}</dd>
                          </div>
                        )}
                      </dl>
                    </section>
                  ))}
                </div>
              )}
            </>
          )
        }}
      </State>
    </>
  )
}
