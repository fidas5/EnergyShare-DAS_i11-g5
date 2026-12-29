import { useState } from 'react'
import {
  ArrowRight,
  ArrowDown,
  CirclePlay,
  Sun,
  Sunrise,
  Sunset,
  ChartSpline,
  Store,
  CalendarCheck2,
} from 'lucide-react'
import { login } from './api'
import './Landing.css'

const moments = [
  ['Matin', Sunrise, 3, 3, 'Le foyer consomme tout ce que ses panneaux produisent.'],
  ['Midi', Sun, 8, 3, 'Le foyer peut proposer ses 5 kWh de surplus sur le marché local.'],
  [
    'Soir',
    Sunset,
    1,
    4,
    'Le foyer a besoin de 3 kWh supplémentaires. Il peut chercher une offre dans sa zone.',
  ],
]
function Example() {
  const [moment, setMoment] = useState('Midi')
  const [, , production, consumption, message] = moments.find(([name]) => name === moment)
  return (
    <div className="day-example">
      <h3>Une journée type à Tunis</h3>
      <p>Exemple simulé pour un foyer</p>
      <div className="times">
        {moments.map(([name, Icon]) => (
          <button key={name} aria-pressed={name === moment} onClick={() => setMoment(name)}>
            <Icon />
            {name}
          </button>
        ))}
      </div>
      {[
        ['Production', production],
        ['Consommation', consumption],
      ].map(([name, value]) => (
        <div className="meter" key={name}>
          <strong>{name}</strong>
          <b>{value} kWh</b>
          <div>
            <i style={{ width: value * 10 + '%' }} />
          </div>
        </div>
      ))}
      <p role="status">{message}</p>
    </div>
  )
}

export default function Landing() {
  return (
    <main className="landing" id="accueil">
      <div className="welcome">
        <div className="welcome-bar wrap">
          <a className="brand" href="#accueil">
            <img src="/mark.svg" alt="" />
            Energy<span>Share</span>
          </a>
          <div className="welcome-links" role="navigation" aria-label="Présentation">
            <a href="#origine">Notre histoire</a>
            <a href="#projet">Le projet</a>
          </div>
          <button onClick={login}>
            Se connecter <ArrowRight />
          </button>
        </div>
        <div className="welcome-content wrap">
          <img
            className="village"
            src="/village.svg"
            alt="Sur la côte tunisienne, deux maisons partagent leur énergie solaire."
          />
          <div className="welcome-copy">
            <span className="place">
              <Sun /> Tunisie · Été 2026
            </span>
            <h1>
              L’énergie solaire,
              <br />
              <span>entre voisins.</span>
            </h1>
            <p>
              Avec EnergyShare, suivez votre consommation, proposez votre surplus solaire et trouvez de
              l’énergie près de chez vous.
            </p>
            <div className="welcome-actions">
              <a className="btn" href="#origine">
                Découvrir le projet <ArrowDown />
              </a>
              <a href="/demo">
                <CirclePlay /> Voir la démo
              </a>
            </div>
          </div>
        </div>
      </div>
      <section className="story wrap" id="origine">
        <div>
          <span className="kicker">Notre histoire</span>
          <h2>Tout a commencé un été en Tunisie.</h2>
          <p>
            À l’été 2026, chez nous en Tunisie, la chaleur s’installait dès le matin. L’après-midi, les
            climatiseurs tournaient à plein régime. Et sur les toits du quartier, les panneaux solaires
            produisaient parfois plus que ce que certains foyers consommaient.
          </p>
          <p>
            On s’est alors posé une question.{' '}
            <strong>Et si le surplus d’une maison pouvait servir à la famille d’à côté&nbsp;?</strong>
          </p>
          <p>
            C’est de cette idée qu’est né EnergyShare, une plateforme qui met en relation les foyers
            d’une même zone pour faciliter les échanges d’énergie solaire.
          </p>
        </div>
        <Example />
      </section>
      <section id="projet">
        <div className="wrap">
          <span className="kicker">Le projet EnergyShare</span>
          <h2>Comment partager son énergie&nbsp;?</h2>
          <div className="steps">
            <div>
              <ChartSpline />
              <h3>Suivez votre bilan</h3>
              <p>
                Saisissez vos relevés et comparez votre production à votre consommation pour identifier
                un surplus ou un besoin.
              </p>
            </div>
            <div>
              <Store />
              <h3>Consultez le marché</h3>
              <p>
                Publiez une offre en précisant la quantité, le prix et le créneau, ou cherchez les offres
                disponibles dans votre zone.
              </p>
            </div>
            <div>
              <CalendarCheck2 />
              <h3>Réservez et suivez</h3>
              <p>
                Choisissez la quantité à réserver, puis retrouvez vos réservations et l’historique de vos
                transactions dans votre espace.
              </p>
            </div>
          </div>
          <button onClick={login}>
            Accéder à mon espace <ArrowRight />
          </button>
        </div>
      </section>
    </main>
  )
}
