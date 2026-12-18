import { Component, Input, OnChanges, OnDestroy, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MtIconComponent } from './mt-icon.component';
import { FlowStep, FlowTrace, NodeId, StepState } from './maintenance-flow';

/** Un bloc du schéma d'architecture. x et y sont dans un repère 1000 x 290. */
interface DiagramNode {
  id: NodeId; x: number; y: number; name: string; port: string; icon: string;
  role: string; code: string;
}

export const NODES: DiagramNode[] = [
  { id: 'angular', x: 92, y: 62, name: 'Angular', port: ':4200', icon: 'pointer',
    role: 'L’interface que vous utilisez. Elle n’appelle QUE la Gateway (http://localhost:9000), jamais un microservice directement.',
    code: 'Frontend/src/app/maintenance/maintenance.service.ts' },
  { id: 'gateway', x: 330, y: 62, name: 'API Gateway', port: ':9000', icon: 'route',
    role: 'Porte d’entrée unique. Selon le chemin (/api/maintenances/**), elle choisit le service, puis demande son adresse à Eureka (lb://maintenance).',
    code: 'infra/api-gateway/src/main/resources/application.properties' },
  { id: 'maintenance', x: 600, y: 62, name: 'Maintenance', port: ':8083', icon: 'wrench',
    role: 'Notre microservice : règles métier (cycle de vie), base MySQL, appels OpenFeign vers Accommodation, événements RabbitMQ.',
    code: 'Backend/maintenance-service/…/service/MaintenanceService.java' },
  { id: 'accommodation', x: 888, y: 62, name: 'Accommodation', port: ':8081', icon: 'bed',
    role: 'Service des chambres. Maintenance l’interroge en SYNCHRONE avec OpenFeign : la chambre existe-t-elle ? Puis change son statut.',
    code: 'Backend/maintenance-service/…/client/AccommodationClient.java' },
  { id: 'eureka', x: 330, y: 222, name: 'Eureka', port: ':8761', icon: 'target',
    role: 'L’annuaire : chaque microservice s’y inscrit au démarrage avec son adresse. La Gateway et OpenFeign le consultent.',
    code: '@EnableDiscoveryClient dans MaintenanceApplication.java' },
  { id: 'mysql', x: 512, y: 222, name: 'MySQL', port: 'maintenance_db', icon: 'database',
    role: 'La base de Maintenance (table maintenance). Spring Data JPA écrit le SQL à partir des noms de méthodes.',
    code: 'Backend/maintenance-service/…/repository/MaintenanceRepository.java' },
  { id: 'rabbitmq', x: 700, y: 222, name: 'RabbitMQ', port: 'stayeasy.events', icon: 'mail',
    role: 'Le facteur ASYNCHRONE. Maintenance dépose un événement sur l’exchange topic stayeasy.events et continue sans attendre.',
    code: 'producer/MaintenanceProducer.java + config/RabbitMQConfig.java' },
  { id: 'notification', x: 888, y: 222, name: 'Notification', port: ':8086', icon: 'bell',
    role: 'Écoute la file notification.queue (@RabbitListener). Elle reçoit « maintenance.completed » et prévient le client.',
    code: 'Backend/notification-service (service de l’équipe)' },
];

/** Les liaisons possibles (dessinées en pointillés discrets en permanence). */
const LINKS: [NodeId, NodeId][] = [
  ['angular', 'gateway'], ['gateway', 'eureka'], ['gateway', 'maintenance'], ['maintenance', 'eureka'],
  ['maintenance', 'mysql'], ['maintenance', 'accommodation'], ['maintenance', 'rabbitmq'], ['rabbitmq', 'notification'],
];

export const KIND_LABEL: Record<FlowStep['kind'], string> = {
  http: 'HTTP', lookup: 'Eureka', feign: 'OpenFeign', sql: 'SQL', amqp: 'RabbitMQ', rule: 'Règle', check: 'Vérif.',
};

const W = 1000;
const H = 290;
/** Position des pastilles numérotées le long d'un trait (1re, 2e, 3e fois qu'il est utilisé). */
const BADGE_POSITIONS = [0.42, 0.62, 0.52, 0.32];

@Component({
  selector: 'mt-flow',
  standalone: true,
  imports: [CommonModule, MtIconComponent],
  templateUrl: './flow-diagram.component.html',
  styleUrls: ['./flow-diagram.component.scss'],
})
export class FlowDiagramComponent implements OnChanges, OnDestroy {
  /** La requête à expliquer (null = rien à afficher). */
  @Input() trace: FlowTrace | null = null;
  /** État des services (true = en ligne, false = hors ligne, absent = inconnu). */
  @Input() health: Partial<Record<NodeId, boolean>> = {};
  /** Instance de Maintenance qui a répondu (ex. "maintenance:8083"). */
  @Input() instance = '';

  readonly nodes = NODES;
  readonly kindLabel = KIND_LABEL;
  selectedNode: DiagramNode | null = null;
  /** Nombre d'étapes déjà révélées par l'animation. */
  shown = 0;
  private timer: ReturnType<typeof setInterval> | null = null;

  ngOnChanges(changes: SimpleChanges): void {
    const change = changes['trace'];
    if (change && change.previousValue?.id !== change.currentValue?.id) {
      this.replay();
    }
  }

  ngOnDestroy(): void { this.stop(); }

  /** Rejoue l'animation : une étape toutes les 0,45 s. */
  replay(): void {
    this.stop();
    this.shown = this.trace ? 1 : 0;
    this.timer = setInterval(() => {
      if (!this.trace || this.shown >= this.trace.steps.length) { this.stop(); return; }
      this.shown++;
    }, 450);
  }

  private stop(): void {
    if (this.timer) { clearInterval(this.timer); this.timer = null; }
  }

  pos(id: NodeId): DiagramNode { return this.nodes.find(n => n.id === id)!; }
  left(x: number): string { return (x / W) * 100 + '%'; }
  top(y: number): string { return (y / H) * 100 + '%'; }

  get staticLinks(): { d: string }[] {
    return LINKS.map(([a, b]) => ({ d: this.line(a, b) }));
  }

  /** Traits colorés des étapes déjà révélées (sauf règles et vérifications, qui allument un seul bloc). */
  get segments(): { d: string; cls: string; key: string }[] {
    if (!this.trace) return [];
    return this.trace.steps.slice(0, this.shown)
      .map((s, i) => ({ s, i }))
      .filter(({ s }) => s.from !== s.to && s.kind !== 'check')
      .map(({ s, i }) => ({
        d: this.line(s.from, s.to),
        cls: `seg kind-${s.kind} state-${s.state}${i === this.shown - 1 ? ' current' : ''}`,
        key: `${this.trace!.id}-${i}`,
      }));
  }

  /** Pastilles numérotées posées sur les traits, pour faire le lien avec la liste des étapes. */
  get badges(): { n: number; x: string; y: string; state: StepState; kind: string }[] {
    if (!this.trace) return [];
    const used = new Map<string, number>();
    const result: { n: number; x: string; y: string; state: StepState; kind: string }[] = [];
    this.trace.steps.slice(0, this.shown).forEach((s, i) => {
      if (s.kind === 'check') return;
      const a = this.pos(s.from);
      const b = this.pos(s.to);
      if (s.from === s.to) {
        // règle métier : pastille posée au-dessus du bloc (pas de trait), décalée si plusieurs
        const k = used.get('self') ?? 0;
        used.set('self', k + 1);
        result.push({ n: i + 1, x: this.left(a.x + 60 - k * 28), y: this.top(a.y - 40), state: s.state, kind: s.kind });
        return;
      }
      const key = [s.from, s.to].sort().join('|');
      const k = used.get(key) ?? 0;
      used.set(key, k + 1);
      const t = BADGE_POSITIONS[k % BADGE_POSITIONS.length];
      result.push({ n: i + 1, x: this.left(a.x + (b.x - a.x) * t), y: this.top(a.y + (b.y - a.y) * t), state: s.state, kind: s.kind });
    });
    return result;
  }

  /** État d'un bloc : le pire état parmi les étapes révélées qui le touchent. */
  nodeState(id: NodeId): string {
    if (!this.trace) return '';
    const steps = this.trace.steps.slice(0, this.shown).filter(s => s.to === id || (s.from === id && s.kind !== 'check'));
    if (!steps.length) return '';
    const current = this.trace.steps[this.shown - 1];
    const states = steps.map(s => s.state);
    const worst = states.includes('error') ? 'error' : states.includes('warn') ? 'warn'
      : states.includes('wait') ? 'wait' : states.every(s => s === 'skip') ? '' : 'ok';
    const isCurrent = current && (current.to === id || (current.from === id && current.from === current.to));
    return `lit-${worst}${isCurrent ? ' is-current' : ''}`;
  }

  healthOf(id: NodeId): string {
    const h = this.health[id];
    return h === true ? 'up' : h === false ? 'down' : 'unknown';
  }

  portOf(node: DiagramNode): string {
    if (node.id === 'maintenance' && this.instance.includes(':')) return ':' + this.instance.split(':').pop();
    return node.port;
  }

  trackKey(_: number, s: { key: string }): string { return s.key; }

  toggle(node: DiagramNode): void {
    this.selectedNode = this.selectedNode?.id === node.id ? null : node;
  }

  private line(a: NodeId, b: NodeId): string {
    const p = this.pos(a);
    const q = this.pos(b);
    return `M ${p.x} ${p.y} L ${q.x} ${q.y}`;
  }
}
