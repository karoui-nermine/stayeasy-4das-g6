import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { AppComponent } from './app.component';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';

const API = 'http://localhost:8088';
const KEYCLOAK = 'http://localhost:8180/realms/stayeasy/protocol/openid-connect/token';

describe('Colocation Â· test navigateur avec les microservices locaux', () => {
  let fixture: ComponentFixture<AppComponent>;
  let api: ApiService;
  let auth: any;
  let ownerToken = '';
  let travelerToken = '';
  let ownerId = '';
  let travelerId = '';
  let accommodation: any;
  const runId = `E2E-${Date.now()}`;

  async function getToken(username: string, password: string): Promise<{ token: string; subject: string }> {
    const response = await fetch(KEYCLOAK, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ client_id: 'stayeasy-frontend', grant_type: 'password', username, password })
    });
    if (!response.ok) throw new Error(`Keycloak login ${username}: HTTP ${response.status}`);
    const body = await response.json();
    const payload = body.access_token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return { token: body.access_token, subject: JSON.parse(atob(payload)).sub };
  }

  async function apiFetch(path: string, token: string, method = 'GET', data?: unknown): Promise<any> {
    const response = await fetch(`${API}${path}`, {
      method,
      headers: { Authorization: `Bearer ${token}`, ...(data ? { 'Content-Type': 'application/json' } : {}) },
      ...(data ? { body: JSON.stringify(data) } : {})
    });
    const text = await response.text();
    if (!response.ok) throw new Error(`${method} ${path}: HTTP ${response.status} ${text}`);
    return text ? JSON.parse(text) : null;
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function clickButton(text: string, parent: ParentNode = fixture.nativeElement): HTMLButtonElement {
    const button = Array.from(parent.querySelectorAll('button')).find(candidate =>
      (candidate.textContent || '').replace(/[^a-zA-Z0-9]/g, '').toLowerCase().includes(text.replace(/[^a-zA-Z0-9]/g, '').toLowerCase())
    ) as HTMLButtonElement | undefined;
    if (!button) throw new Error(`Bouton introuvable: ${text}`);
    button.click();
    return button;
  }

  function setField(form: ParentNode, selector: string, value: string): void {
    const field = form.querySelector(selector) as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement | null;
    if (!field) throw new Error(`Champ introuvable: ${selector}`);
    field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
  }

  function dateInput(daysFromNow: number): string {
    const date = new Date();
    date.setDate(date.getDate() + daysFromNow);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  function dateTimeInput(daysFromNow: number): string { return `${dateInput(daysFromNow)}T10:00`; }

  async function createRecord(kind: 'activity' | 'vote' | 'feedback', title: string): Promise<void> {
    const tabs = fixture.nativeElement.querySelector('.tabs') as HTMLElement;
    const label = kind === 'activity' ? 'ActivitÃ©s' : kind === 'vote' ? 'Votes' : 'Avis';
    clickButton(label, tabs);
    await settle();
    const action = kind === 'activity' ? 'Ajouter une activitÃ©' : kind === 'vote' ? 'CrÃ©er un vote' : 'Ã‰crire un avis';
    clickButton(action);
    await settle();
    const form = fixture.nativeElement.querySelector('form.compact-form') as HTMLFormElement;
    if (kind === 'activity') {
      setField(form, '[name="activityStay"]', String(fixture.componentInstance.selectedStay.id));
      setField(form, '[name="activityTitle"]', title);
      setField(form, '[name="activityDate"]', dateTimeInput(20));
      setField(form, '[name="activityLocation"]', 'Tabarka');
      clickButton('CrÃ©er lâ€™activitÃ©', form);
    } else if (kind === 'vote') {
      setField(form, '[name="voteStay"]', String(fixture.componentInstance.selectedStay.id));
      setField(form, '[name="voteTitle"]', title);
      setField(form, '[name="voteOptions"]', 'Kayak, randonnÃ©e');
      clickButton('CrÃ©er le vote', form);
    } else {
      setField(form, '[name="feedbackStay"]', String(fixture.componentInstance.selectedStay.id));
      setField(form, '[name="feedbackComment"]', title);
      const rating = form.querySelector('[name="rating"]') as HTMLSelectElement;
      rating.selectedIndex = Array.from(rating.options).findIndex(option => option.textContent?.includes('Excellent'));
      rating.dispatchEvent(new Event('change', { bubbles: true }));
      fixture.detectChanges();
      clickButton('Publier mon avis', form);
    }
    await settle();
    expect(fixture.nativeElement.textContent).toContain(title);
  }

  beforeEach(async () => {
    const owner = await getToken('proprio', 'proprio');
    const traveler = await getToken('voyageur', 'voyageur');
    ownerToken = owner.token;
    ownerId = owner.subject;
    travelerToken = traveler.token;
    travelerId = traveler.subject;

    const homes = await apiFetch('/api/accommodations', ownerToken);
    accommodation = homes.find((home: any) => home.pricePerNight) ?? await apiFetch('/api/accommodations', ownerToken, 'POST', {
      name: `StayEasy E2E ${runId}`,
      description: 'HÃ©bergement temporaire pour le parcours E2E.',
      address: '1 rue du Test',
      city: 'Tabarka',
      type: 'MAISON_HOTES',
      maxCapacity: 6,
      pricePerNight: 120,
      ownerId: 'proprio',
      status: 'ACTIVE'
    });

    auth = {
      token: ownerToken,
      username: 'proprio',
      userId: ownerId,
      init: async () => undefined,
      refresh: async () => undefined,
      logout: async () => undefined
    };

    await TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        ApiService,
        { provide: AuthService, useValue: auth }
      ]
    }).compileComponents();

    api = TestBed.inject(ApiService);
    fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => fixture?.destroy());

  it('crÃ©e un sÃ©jour, le rejoint, calcule le matching et gÃ¨re activitÃ©s, votes et avis via le frontend', async () => {
    spyOn(window, 'confirm').and.returnValue(true);
    const component = fixture.componentInstance;
    const title = `SÃ©jour E2E ${runId}`;
    const menu = fixture.nativeElement.querySelector('.sidebar') as HTMLElement;
    clickButton('Colocation', menu);
    await settle();

    clickButton('Nouveau sÃ©jour');
    await settle();
    const stayForm = fixture.nativeElement.querySelector('form.stay-form') as HTMLFormElement;
    setField(stayForm, '[name="title"]', title);
    setField(stayForm, '[name="description"]', 'Parcours rÃ©el depuis le frontend.');
    setField(stayForm, '[name="startDate"]', dateInput(10));
    setField(stayForm, '[name="endDate"]', dateInput(12));
    setField(stayForm, '[name="maxParticipants"]', '3');
    setField(stayForm, '[name="experienceType"]', 'NATURE');
    setField(stayForm, '[name="accommodationId"]', String(accommodation.id));
    clickButton('CrÃ©er le sÃ©jour', stayForm);
    await settle();

    expect(fixture.nativeElement.textContent).toContain(title);
    let createdStay = component.stays.find(stay => stay.title === title);
    expect(createdStay).toBeTruthy();
    expect(createdStay.creatorId).toBe(ownerId);

    auth.token = travelerToken;
    auth.username = 'voyageur';
    auth.userId = travelerId;
    await component.refreshColocation();
    createdStay = component.stays.find(stay => stay.title === title);
    await component.selectStay(createdStay);
    await settle();
    clickButton('Rejoindre ce sÃ©jour');
    await settle();

    expect(fixture.nativeElement.textContent).toContain('Dans le groupe');
    expect(component.members.some(member => member.userId === travelerId)).toBeTrue();

    clickButton('Calculer â†’');
    await settle();
    setField(fixture.nativeElement, '[name="matchBudget"]', '150');
    setField(fixture.nativeElement, '[name="matchPreference"]', 'NATURE');
    clickButton('Calculer mon score');
    await settle();
    expect(component.matchResult).toBe(100);

    await createRecord('activity', `RandonnÃ©e ${runId}`);
    await createRecord('vote', `Choix du groupe ${runId}`);
    await createRecord('feedback', `SÃ©jour rÃ©ussi ${runId}`);

    const members = await api.get<any[]>(`/api/v1/shared-stays/${createdStay.id}/members`);
    expect(members.length).toBe(2);
    expect(component.activities.some(item => item.title === `RandonnÃ©e ${runId}`)).toBeTrue();
    expect(component.votes.some(item => item.title === `Choix du groupe ${runId}`)).toBeTrue();
    expect(component.feedbacks.some(item => item.comment === `SÃ©jour rÃ©ussi ${runId}`)).toBeTrue();
  });
});

