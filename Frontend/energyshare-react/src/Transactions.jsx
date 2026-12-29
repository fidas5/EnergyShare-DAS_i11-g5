import { useState } from 'react'
import { session } from './api'
import { useData, fmt, time } from './data'
import { State, Head, Details, Empty, Status } from './ui'
function Document({ url, history }) {
  const result = useData(url)
  return (
    <State query={result}>
      {(r) =>
        history ? (
          r.map((entry, i) => (
            <p key={i}>
              {time(entry.changedAt)} <Status value={entry.toStatus} /> {entry.reason}
            </p>
          ))
        ) : (
          <Details
            data={r}
            fields={[
              ['receiptNumber', 'Reçu'],
              ['energyKwh', 'Énergie (kWh)'],
              ['pricePerKwh', 'DT/kWh'],
              ['totalAmount', 'Montant (DT)'],
              ['paymentMethod', 'Mode'],
              ['paymentReference', 'Référence'],
              ['paidAt', 'Paiement', 'datetime-local'],
            ]}
          />
        )
      }
    </State>
  )
}
export default function Transactions({ open, version }) {
  const [page, set] = useState(0)
  const result = useData('transactions?page=' + page + '&size=12', version)
  return (
    <>
      <Head
        title="Transactions"
        sub="Historique des échanges et paiements simulés en dinars tunisiens."
      />
      <State query={result}>
        {({ content, totalPages }) => (
          <>
            {!content.length && <Empty />}
            <div className="cards">
              {content.map((t) => {
                const path = 'transactions/' + t.id + '/'
                const buyer = session.sub === t.buyerId
                const pending = t.status === 'PENDING_PAYMENT'
                const paid = t.status === 'PAID'
                return (
                  <section className="panel deal" key={t.id}>
                    <div className="row">
                      <b>Transaction #{t.id}</b>
                      <Status value={t.status} />
                    </div>
                    <h2>
                      {fmt(t.totalAmount)} DT · {fmt(t.energyKwh)} kWh
                    </h2>
                    <p>
                      Foyer {t.sellerHouseholdId} → Foyer {t.buyerHouseholdId} · {time(t.createdAt)}
                    </p>
                    <div className="actions">
                      {pending && buyer && (
                        <button
                          onClick={() =>
                            open({
                              title: 'Paiement simulé · ' + fmt(t.totalAmount) + ' DT',
                              url: path + 'payments',
                              fields: [['method', 'Mode de paiement', ['WALLET', 'BANK_TRANSFER']]],
                              submit: 'Simuler le paiement',
                            })
                          }
                        >
                          Payer
                        </button>
                      )}
                      {paid && (session.admin || session.sub === t.sellerId) && (
                        <button
                          onClick={() =>
                            open({
                              title: 'Finaliser l’échange ?',
                              url: path + 'complete',
                              method: 'patch',
                              submit: 'Confirmer',
                            })
                          }
                        >
                          Finaliser
                        </button>
                      )}
                      {(pending || paid) && (session.admin || buyer) && (
                        <button
                          className="light"
                          onClick={() =>
                            open({
                              title: 'Annuler cette transaction ?',
                              url: path + 'cancel',
                              method: 'patch',
                              fields: [['reason?', 'Motif (facultatif)']],
                              submit: 'Confirmer',
                            })
                          }
                        >
                          Annuler
                        </button>
                      )}
                      <button
                        className="light"
                        onClick={() =>
                          open({
                            title: 'Historique',
                            url: session.preview ? 'preview' : null,
                            body: session.preview ? null : <Document history url={path + 'history'} />,
                          })
                        }
                      >
                        Historique
                      </button>
                      {t.status === 'COMPLETED' && (
                        <button
                          className="light"
                          onClick={() =>
                            open({
                              title: 'Reçu',
                              url: session.preview ? 'preview' : null,
                              body: session.preview ? null : <Document url={path + 'receipt'} />,
                            })
                          }
                        >
                          Reçu
                        </button>
                      )}
                    </div>
                  </section>
                )
              })}
            </div>
            {totalPages > 1 && (
              <div className="actions">
                <button disabled={!page} onClick={() => set(page - 1)}>
                  Précédent
                </button>
                {page + 1} / {totalPages}
                <button disabled={page + 1 >= totalPages} onClick={() => set(page + 1)}>
                  Suivant
                </button>
              </div>
            )}
          </>
        )}
      </State>
    </>
  )
}
