import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { session } from './api'
import { useData, house, fmt, day } from './data'
import { State, Head, Tabs, Details, Add, Edit, Empty, Status } from './ui'
import { editForm, remove, fields, readingForm } from './forms'
const monitor = { readings: 'Relevés', balances: 'Bilans', alerts: 'Alertes', surplus: 'Surplus' }
const adminTabs = {
  households: 'Foyers',
  users: 'Utilisateurs',
  'solar-installations': 'Installations solaires',
}
const nouns = {
  households: 'un foyer',
  users: 'un utilisateur',
  'solar-installations': 'une installation',
  balances: 'un bilan',
  alerts: 'une alerte',
  readings: 'un relevé',
}
function Surplus({ base, version }) {
  const [from, start] = useState(day())
  const [to, end] = useState(day())
  const result = useData(
    from && to && from <= to ? base + 'surplus?from=' + from + '&to=' + to : null,
    version,
  )
  return (
    <section className="panel">
      <div className="actions">
        <label>
          Du
          <input type="date" value={from} onChange={(e) => start(e.target.value)} />
        </label>
        <label>
          Au
          <input type="date" value={to} onChange={(e) => end(e.target.value)} />
        </label>
      </div>
      {session.preview ? (
        <p>Connectez-vous pour calculer le surplus de votre foyer sur cette période.</p>
      ) : (
        <State query={result}>
          {(data) => (data ? <h1>{fmt(data.surplusKwh)} kWh</h1> : <p>Vérifiez la période.</p>)}
        </State>
      )}
    </section>
  )
}
export function Profile({ version, open }) {
  const user = useData('users/me', version, true)
  const home = useData(house(session.id) ? 'households/me' : null, version)
  return (
    <>
      <Head
        title={session.admin ? 'Profil administrateur' : 'Mon foyer'}
        sub={
          session.admin
            ? 'Accès global aux foyers et aux échanges.'
            : 'Votre profil et votre participation au réseau.'
        }
      />
      <div className="cards">
        <section className="panel">
          <h2>Mon profil</h2>
          <State query={user}>
            {(u) =>
              u ? (
                <>
                  <Details
                    data={u}
                    fields={
                      session.admin ? fields.users : [...fields.users, ['householdId', 'Foyer n°']]
                    }
                  />
                  {!session.admin &&
                    !session.preview &&
                    String(u.householdId ?? '') !== (session.id || '') && (
                      <p role="alert">
                        Le foyer du profil diffère de celui de la session. Contactez un administrateur.
                      </p>
                    )}
                </>
              ) : (
                <>
                  <p>Terminez la création de votre profil EnergyShare.</p>
                  <button
                    onClick={() =>
                      open(
                        editForm(
                          'Créer mon profil',
                          'users',
                          null,
                          { role: 'MEMBER' },
                          { firstName: session.name, lastName: session.lastName, email: session.email },
                        ),
                      )
                    }
                  >
                    Créer mon profil
                  </button>
                </>
              )
            }
          </State>
        </section>
        {session.admin ? (
          <section className="panel">
            <h2>Accès administrateur</h2>
            <p>
              Compte indépendant des foyers. Sélectionnez un foyer dans Administration pour consulter ses
              relevés.
            </p>
            <Link className="more" to="/admin">
              Gérer les foyers →
            </Link>
            <Link className="more" to="/reservations">
              Toutes les réservations →
            </Link>
          </section>
        ) : (
          <section className="panel">
            <h2>Mon logement</h2>
            <State query={home}>
              {(h) =>
                h ? (
                  <Details fields={fields.households} data={h} />
                ) : (
                  <p>Aucun foyer associé. Contactez un administrateur pour associer votre compte.</p>
                )
              }
            </State>
          </section>
        )}
      </div>
    </>
  )
}
export function Records({ version, open, admin = false }) {
  const [params, set] = useSearchParams()
  const tabs = admin ? adminTabs : monitor
  const key = Object.hasOwn(tabs, params.get('vue')) ? params.get('vue') : Object.keys(tabs)[0]
  const target = session.admin ? params.get('foyer') : null
  const id = /^[1-9]\d*$/.test(target) ? target : house(session.id)
  const base = admin ? '' : id ? 'energy/households/' + id + '/' : null
  const result = useData(base !== null && key !== 'surplus' ? base + key : null, version)
  const resource = admin ? key : 'energy/' + key
  function edit(item) {
    const form = editForm(
      (item ? 'Modifier ' : 'Ajouter ') + nouns[key],
      resource,
      item,
      admin ? {} : { householdId: id },
      { periodStart: day(-6), periodEnd: day(), active: true },
    )
    if (key === 'users' && item.role === 'ADMIN') {
      form.payload = { role: 'ADMIN', householdId: null }
    } else if (key === 'users')
      form.fields = [
        ...fields.users,
        ['householdId?', 'Foyer n°', 'number', 1, 1],
        ['role', 'Rôle métier', ['MEMBER', 'HOUSEHOLD_OWNER']],
      ]
    open(key === 'readings' ? readingForm(id, item) : form)
  }
  if (!admin && session.admin && !id)
    return (
      <>
        <Head title="Suivi énergétique" sub="Choisissez le foyer à consulter." />
        <Link to="/admin">Sélectionner un foyer dans Administration →</Link>
      </>
    )
  return (
    <>
      <Head
        title={admin ? 'Administration' : 'Suivi énergétique'}
        sub={
          admin
            ? 'Gestion des profils, des foyers et des équipements.'
            : id
              ? 'Foyer n° ' + id
              : 'Aucun foyer associé.'
        }
      >
        {base !== null && key !== 'surplus' && key !== 'users' && (
          <Add onClick={() => edit()}>Ajouter {nouns[key]}</Add>
        )}
      </Head>
      <Tabs
        items={tabs}
        value={key}
        onChange={(vue) => set({ vue, ...(target ? { foyer: target } : {}) })}
      />
      {base === null ? (
        <Empty>
          {session.admin ? (
            <Link to="/admin">Sélectionner un foyer dans Administration</Link>
          ) : (
            'Contactez votre administrateur.'
          )}
        </Empty>
      ) : key === 'surplus' ? (
        <Surplus base={base} version={version} />
      ) : (
        <State query={result}>
          {(rows) =>
            rows.length ? (
              <div className="cards">
                {[...rows]
                  .sort((a, b) =>
                    String(b.readingDate || b.createdAt || '').localeCompare(
                      String(a.readingDate || a.createdAt || ''),
                    ),
                  )
                  .map((item) => {
                    const info =
                      key === 'balances'
                        ? [
                            ...fields.balances,
                            ['totalProductionKwh', 'Production (kWh)'],
                            ['totalConsumptionKwh', 'Consommation (kWh)'],
                            ['surplusKwh', 'Surplus (kWh)'],
                          ]
                        : key === 'users'
                          ? [...fields.users, ['role', 'Rôle'], ['householdId', 'Foyer']]
                          : fields[key]
                    return (
                      <section className="panel" key={item.id}>
                        <div className="row">
                          <b>
                            {item.name || item.firstName || tabs[key]} · #{item.id}
                          </b>
                          <div className="actions">
                            <Edit
                              onEdit={() => edit(item)}
                              onDelete={
                                key !== 'readings' || session.admin
                                  ? () => open(remove(resource + '/' + item.id))
                                  : null
                              }
                            />
                          </div>
                        </div>
                        <Details
                          data={item}
                          fields={info.map(([k, ...args]) => [k.replace('?', ''), ...args])}
                        />
                        {key === 'alerts' && item.status === 'UNREAD' && (
                          <button
                            className="light"
                            onClick={() =>
                              open({
                                title: 'Marquer comme lue ?',
                                url: resource + '/' + item.id + '/status',
                                method: 'patch',
                                payload: { status: 'READ' },
                              })
                            }
                          >
                            Marquer comme lue
                          </button>
                        )}
                        {key === 'households' && (
                          <Link to={'/suivi?foyer=' + item.id}>Suivi énergétique →</Link>
                        )}
                        {item.participationStatus && <Status value={item.participationStatus} />}
                      </section>
                    )
                  })}
              </div>
            ) : (
              <Empty />
            )
          }
        </State>
      )}
    </>
  )
}
