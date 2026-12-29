import { useEffect, useRef, useState } from 'react'
import { X, Inbox, LoaderCircle, PenLine, Trash2, Plus } from 'lucide-react'
import { api, explain, login, session } from './api'
import { date, fmt, time } from './data'

export function State({ query, children }) {
  if (query.loading)
    return (
      <p className="empty">
        <LoaderCircle className="spin" /> Chargement…
      </p>
    )
  if (query.error)
    return (
      <p role="alert">
        {query.error}{' '}
        <button className="plain" onClick={() => location.reload()}>
          Réessayer
        </button>
      </p>
    )
  return children(query.data)
}
export function Empty({ children = 'Aucun résultat pour le moment.' }) {
  return (
    <div className="empty">
      <Inbox />
      {children}
    </div>
  )
}
const labels = {
  ACTIVE: 'Active',
  OPEN: 'Ouverte',
  PENDING: 'En attente',
  CONFIRMED: 'Confirmée',
  CANCELLED: 'Annulée',
  EXPIRED: 'Expirée',
  COMPLETED: 'Terminée',
  PAID: 'Payée',
  PENDING_PAYMENT: 'À payer',
  READ: 'Lue',
  UNREAD: 'Non lue',
  ARCHIVED: 'Archivée',
  SUSPENDED: 'Suspendu',
  FULFILLED: 'Satisfaite',
  PARTIALLY_FULFILLED: 'Partielle',
}
export function Status({ value }) {
  return <span className={'status ' + value}>{labels[value] || value}</span>
}
export function Tabs({ items, value, onChange }) {
  return (
    <div className="tabs">
      {Object.entries(items).map(([key, label]) => (
        <button key={key} className={key === value ? 'selected' : ''} onClick={() => onChange(key)}>
          {label}
        </button>
      ))}
    </div>
  )
}
export function Head({ title, sub, children }) {
  return (
    <div className="head">
      <div>
        <h1>{title}</h1>
        <p>{sub}</p>
      </div>
      {children}
    </div>
  )
}
export function Add({ onClick, children }) {
  return (
    <button onClick={onClick}>
      <Plus />
      {children}
    </button>
  )
}
export function Edit({ onEdit, onDelete }) {
  return (
    <>
      {onEdit && (
        <button title="Modifier" className="icon" onClick={onEdit}>
          <PenLine />
        </button>
      )}
      {onDelete && (
        <button title="Supprimer ou annuler" className="icon danger" onClick={onDelete}>
          <Trash2 />
        </button>
      )}
    </>
  )
}
export function Details({ data, fields }) {
  return (
    <dl>
      {fields.map(([key, label, type]) => {
        const v = data[key.replace('?', '')]
        return (
          <div key={key}>
            <dt>{label}</dt>
            <dd>
              {v == null
                ? '—'
                : typeof v === 'boolean'
                  ? v
                    ? 'Oui'
                    : 'Non'
                  : type === 'date'
                    ? date(v)
                    : type === 'datetime-local'
                      ? time(v)
                      : typeof v === 'number'
                        ? fmt(v)
                        : String(v)}
            </dd>
          </div>
        )
      })}
    </dl>
  )
}
function Field({ field, initial }) {
  const [name, label, type = 'text', min, step] = field
  const optional = name.endsWith('?')
  const key = optional ? name.slice(0, -1) : name
  const value = initial[key] ?? ''
  const props = { name: key, required: !optional, defaultValue: value }
  return (
    <label>
      {label}
      {Array.isArray(type) ? (
        <select {...props}>
          {type.map((o) => (
            <option key={o} value={o}>
              {labels[o] || o}
            </option>
          ))}
        </select>
      ) : type === 'checkbox' ? (
        <input type="checkbox" name={key} defaultChecked={!!value} />
      ) : (
        <input
          {...props}
          type={type}
          min={min}
          step={step || (type === 'number' ? 'any' : undefined)}
          defaultValue={type === 'datetime-local' ? String(value).slice(0, 16) : value}
        />
      )}
    </label>
  )
}
export function Modal({ config, close, done }) {
  const ref = useRef(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const {
    title,
    fields = [],
    initial = {},
    url,
    method = 'post',
    payload = {},
    body,
    submit,
    after,
  } = config
  useEffect(() => {
    ref.current.showModal()
  }, [])
  async function send(e) {
    e.preventDefault()
    if (busy) return
    if (demo) return login()
    if (!url) return
    const form = new FormData(e.currentTarget)
    const values = { ...payload }
    for (const [name, , type] of fields) {
      const key = name.replace('?', '')
      const value = form.get(key)
      values[key] =
        type === 'checkbox'
          ? form.has(key)
          : !value
            ? null
            : type === 'number'
              ? Number(value)
              : value.trim()
    }
    if (values.endTime <= values.startTime || values.periodEnd < values.periodStart) {
      setError('Vérifiez les dates de début et de fin.')
      return
    }
    setBusy(true)
    try {
      const result = await api(url, method, method === 'delete' ? undefined : values)
      done()
      after?.(result)
    } catch (e) {
      setError(explain(e))
      setBusy(false)
    }
  }
  const demo = session.preview && url
  return (
    <dialog
      ref={ref}
      onCancel={(e) => {
        e.preventDefault()
        if (!busy) close()
      }}
    >
      <div className="row">
        <h2>{title}</h2>
        <button className="icon" aria-label="Fermer" onClick={close} disabled={busy}>
          <X />
        </button>
      </div>
      <form onSubmit={send} onChange={() => setError('')}>
        {body}
        {fields.map((field) => (
          <Field key={field[0]} field={field} initial={initial} />
        ))}
        {demo && (
          <p>Vous consultez des données d’exemple. Connectez-vous pour effectuer cette action.</p>
        )}
        {error && <p role="alert">{error}</p>}
        {url &&
          (demo ? (
            <button type="button" onClick={login}>
              Se connecter
            </button>
          ) : (
            <button disabled={busy}>{busy ? 'En cours…' : submit || 'Enregistrer'}</button>
          ))}
      </form>
    </dialog>
  )
}
