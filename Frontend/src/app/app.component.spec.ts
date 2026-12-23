import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AppComponent } from './app.component';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';

describe('AppComponent · parcours colocation', () => {
  let fixture: ComponentFixture<AppComponent>;
  let api: jasmine.SpyObj<ApiService>;
  let joined = false;

  const stay = {
    id: 17,
    title: 'Escapade nature',
    description: 'Quelques jours au grand air.',
    startDate: '2099-06-10',
    endDate: '2099-06-12',
    maxParticipants: 4,
    currentParticipants: 1,
    experienceType: 'NATURE',
    status: 'OPEN',
    accommodationId: 3,
    creatorId: 'organizer-1'
  };

  const auth = {
    init: async () => undefined,
    refresh: async () => undefined,
    logout: async () => undefined,
    username: 'lina',
    userId: 'traveler-42'
  };

  beforeEach(async () => {
    joined = false;
    api = jasmine.createSpyObj<ApiService>('ApiService', ['get', 'post', 'put', 'delete']);
    api.get.and.callFake(async (path: string) => {
      if (path === '/api/accommodations') return [{ id: 3, name: 'Maison des Oliviers' }] as any;
      if (path === '/api/v1/shared-stays') return [stay] as any;
      if (path === '/api/v1/shared-stays/17/members') return [
        { id: 1, sharedStayId: 17, userId: 'organizer-1', role: 'ORGANIZER' },
        ...(joined ? [{ id: 2, sharedStayId: 17, userId: 'traveler-42', role: 'MEMBER' }] : [])
      ] as any;
      if (path === '/api/v1/activities' || path === '/api/v1/votes' || path === '/api/v1/feedback') return [] as any;
      return [] as any;
    });
    api.post.and.callFake(async (path: string) => {
      if (path.endsWith('/join')) joined = true;
      if (path === '/api/v1/shared-stays') return { ...stay, id: 18, title: 'Nouveau séjour' } as any;
      return {} as any;
    });
    api.put.and.resolveTo({} as any);
    api.delete.and.resolveTo({} as any);

    await TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth }
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  });

  it('affiche les séjours dans la vue Colocation', async () => {
    const colocationLink = Array.from(fixture.nativeElement.querySelectorAll('.sidebar button'))
      .find((button: any) => button.textContent.includes('Colocation')) as HTMLButtonElement;
    colocationLink.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.stay-card h4')?.textContent).toContain('Escapade nature');
    expect(fixture.nativeElement.textContent).toContain('1 / 4 voyageurs');
  });

  it('permet d’ouvrir le groupe et le rejoindre depuis le panneau de détails', async () => {
    const component = fixture.componentInstance;
    await component.open('colocation');
    await component.selectStay(stay);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('organizer-1');
    const joinButton = Array.from(fixture.nativeElement.querySelectorAll('button'))
      .find((button: any) => button.textContent.includes('Rejoindre ce séjour')) as HTMLButtonElement;
    joinButton.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/api/v1/shared-stays/17/join', { userId: 'traveler-42' });
    expect(fixture.nativeElement.textContent).toContain('Dans le groupe');
  });

  it('crée un séjour avec l’identifiant utilisateur connecté et les valeurs numériques normalisées', async () => {
    const component = fixture.componentInstance;
    component.section = 'colocation';
    component.stayForm = {
      title: 'Nouveau séjour', description: '', startDate: '2099-06-10', endDate: '2099-06-12',
      maxParticipants: '5', experienceType: 'NATURE', accommodationId: '3', creatorId: ''
    };
    await component.createStay();

    expect(api.post).toHaveBeenCalledWith('/api/v1/shared-stays', jasmine.objectContaining({
      creatorId: 'traveler-42', accommodationId: 3, maxParticipants: 5, title: 'Nouveau séjour'
    }));
    expect(component.notice).toContain('créé');
  });

  it('envoie les activités, votes et avis aux bonnes routes REST', async () => {
    const component = fixture.componentInstance;
    component.activityFormData = { sharedStayId: '17', title: 'Randonnée', activityDate: '2099-06-10T08:00', location: 'Tabarka' };
    await component.saveRecord('activity');
    component.voteFormData = { sharedStayId: '17', title: 'Choix du dîner', deadline: '', status: 'OPEN', options: 'Poisson, Couscous' };
    await component.saveRecord('vote');
    component.feedbackFormData = { sharedStayId: '17', rating: '5', comment: 'Super séjour !' };
    await component.saveRecord('feedback');

    expect(api.post).toHaveBeenCalledWith('/api/v1/activities', jasmine.objectContaining({ sharedStayId: 17, title: 'Randonnée' }));
    expect(api.post).toHaveBeenCalledWith('/api/v1/votes', jasmine.objectContaining({ sharedStayId: 17, title: 'Choix du dîner' }));
    expect(api.post).toHaveBeenCalledWith('/api/v1/feedback', jasmine.objectContaining({ sharedStayId: 17, userId: 'traveler-42', rating: 5 }));
  });
});
