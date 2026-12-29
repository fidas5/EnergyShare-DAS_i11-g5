import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { MapPin } from 'lucide-react'
import { session } from './api'
import { useData, house, fmt, time, expiryTime } from './data'
import { State, Head, Tabs, Add, Edit, Empty, Status } from './ui'
import { editForm, remove } from './forms'

function Matches({ request, reserve }) {
  const query = useData('matching/requests/' + request.id + '/offers')
  return (
    <State query={query}>
      {(r) =>
        r.matches?.length ? (
          r.matches.map((m) => (
            <div className="row" key={m.offerId}>
              <span>
                {fmt(m.suggestedKwh)} kWh à {fmt(m.pricePerKwh)} DT/kWh
              </span>
              <button
                onClick={() =>
                  reserve(
                    { id: m.offerId, pricePerKwh: m.pricePerKwh, remainingKwh: m.suggestedKwh },
                    request.id,
                  )
                }
              >
                Réserver
              </button>
            </div>
          ))
        ) : (
          <Empty />
        )
      }
    </State>
  )
}
export default function Market({ version, open, reservations = false }) {
  const [params, set] = useSearchParams()
  const [zone, search] = useState('')
  const navigate = useNavigate()
  const id = house(session.id)
  const tabs = reservations
    ? { purchases: 'Mes achats', sales: 'Mes ventes' }
    : {
        offers: 'Offres',
        requests: 'Demandes',
        ...(session.admin ? {} : { mine: 'Mes offres', needs: 'Mes demandes' }),
      }
  const tab = Object.hasOwn(tabs, params.get('vue')) ? params.get('vue') : Object.keys(tabs)[0]
  const mine = ['mine', 'needs'].includes(tab)
  const demand = ['requests', 'needs'].includes(tab)
  const key = demand ? 'requests' : 'offers'
  const path = reservations
    ? 'reservations/' + (tab === 'sales' ? 'seller/' : 'household/') + id
    : key + (mine ? '/household/' + id : '/available')
  const result = useData(!id && (mine || reservations) ? null : path, version)
  function edit(item) {
    const title =
      (item ? 'Modifier ' : demand ? 'Publier ' : 'Créer ') + (demand ? 'une demande' : 'une offre')
    open({
      ...editForm(
        title,
        key,
        item,
        item ? {} : { [demand ? 'buyerHouseholdId' : 'sellerHouseholdId']: id },
      ),
      after: () => set({ vue: demand ? 'needs' : 'mine' }),
    })
  }
  function reserve(o, requestId) {
    open({
      title: 'Réserver de l’énergie',
      url: 'reservations',
      body: (
        <p>
          {fmt(o.remainingKwh)} kWh à {fmt(o.pricePerKwh)} DT/kWh
        </p>
      ),
      fields: [['reservedKwh', 'Quantité à réserver (kWh)', 'number', 0.001]],
      initial: { reservedKwh: o.remainingKwh },
      payload: { buyerHouseholdId: id, offerId: o.id, requestId: requestId || null },
      submit: 'Réserver',
      after: () => navigate('/reservations'),
    })
  }
  const focus = params.get('offre')
  return (
    <>
      <Head
        title={reservations ? 'Réservations' : 'Marché local'}
        sub={
          reservations
            ? 'Suivez vos achats et vos ventes d’énergie.'
            : 'Échangez votre énergie solaire avec les foyers voisins.'
        }
      >
        {!reservations && id && (
          <Add onClick={() => edit()}>{demand ? 'Publier une demande' : 'Créer une offre'}</Add>
        )}
      </Head>
      <Tabs
        items={tabs}
        value={tab}
        onChange={(vue) => {
          search('')
          set({ vue })
        }}
      />
      {!reservations && (
        <div className="actions">
          <input
            className="search"
            placeholder="Rechercher une zone…"
            aria-label="Rechercher une zone"
            value={zone}
            onChange={(e) => search(e.target.value)}
          />
          {focus && (
            <button className="light" onClick={() => set({})}>
              Toutes les offres
            </button>
          )}
        </div>
      )}
      <State query={result}>
        {(data) => {
          if (!data) return <Empty>Un foyer associé est nécessaire.</Empty>
          const rows = data.filter(
            (r) =>
              (!focus || String(r.id) === focus) &&
              (!zone || r.zone?.toLowerCase().includes(zone.trim().toLowerCase())),
          )
          return rows.length ? (
            <div className="cards">
              {rows.map((r) => {
                const owner = String(demand ? r.buyerHouseholdId : r.sellerHouseholdId) === id
                const quantity = reservations
                  ? r.reservedKwh
                  : demand
                    ? r.requestedKwh - (r.reservedKwh || 0)
                    : r.remainingKwh
                const active = ['ACTIVE', 'OPEN', 'PARTIALLY_FULFILLED'].includes(r.status)
                const buy = tab === 'purchases' && r.status === 'PENDING'
                return (
                  <section key={r.id} className="panel deal">
                    <div className="row">
                      <b className="line">
                        <MapPin />
                        {reservations
                          ? 'Foyer n° ' + (tab === 'sales' ? r.buyerHouseholdId : r.sellerHouseholdId)
                          : r.zone}
                      </b>
                      <Status value={r.status} />
                    </div>
                    <h2>
                      {fmt(quantity)} kWh · {fmt(demand ? r.maxPrice : r.pricePerKwh)} DT/kWh
                    </h2>
                    {reservations ? (
                      <p>
                        {fmt(r.reservedKwh * r.pricePerKwh)} DT{' '}
                        {r.status === 'PENDING' && r.expiresAt
                          ? ' · Expire le ' + expiryTime(r.expiresAt)
                          : ''}
                      </p>
                    ) : (
                      <p>
                        {time(r.startTime)} → {time(r.endTime)}
                      </p>
                    )}
                    <div className="actions">
                      {!reservations && !demand && !owner && id && active && quantity > 0 && (
                        <button onClick={() => reserve(r)}>Réserver</button>
                      )}
                      {!reservations && owner && active && (
                        <>
                          <Edit
                            onEdit={() => edit(r)}
                            onDelete={() => open(remove(key + '/' + r.id, 'Annuler la publication ?'))}
                          />
                          {demand && (
                            <button
                              className="light"
                              onClick={() =>
                                open({
                                  title: 'Offres compatibles',
                                  body: <Matches request={r} reserve={reserve} />,
                                })
                              }
                            >
                              Offres compatibles
                            </button>
                          )}
                        </>
                      )}
                      {buy && (
                        <>
                          <button
                            onClick={() =>
                              open({
                                title: 'Créer la transaction ?',
                                url: 'transactions',
                                payload: { reservationId: r.id },
                                body: 'Le paiement simulé se fait dans Transactions.',
                                submit: 'Continuer',
                                after: () => navigate('/transactions'),
                              })
                            }
                          >
                            Passer au paiement
                          </button>
                          <button
                            className="light"
                            onClick={() =>
                              open(remove('reservations/' + r.id, 'Annuler la réservation ?'))
                            }
                          >
                            Annuler
                          </button>
                        </>
                      )}
                      {reservations && session.admin && r.status === 'PENDING' && (
                        <button
                          className="light"
                          onClick={() =>
                            open({
                              title: 'Vérifier l’expiration ?',
                              method: 'patch',
                              url: 'reservations/' + r.id + '/expire',
                            })
                          }
                        >
                          Expirer
                        </button>
                      )}
                    </div>
                  </section>
                )
              })}
            </div>
          ) : (
            <Empty />
          )
        }}
      </State>
    </>
  )
}
