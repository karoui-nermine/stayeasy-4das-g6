import { Component, EventEmitter, OnInit, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';
import { destinationPhotoUrl } from './destination-photo';
import { IconComponent } from './invoices/icon.component';
import { StayStats, StayStatsComponent, average, byMonth, nightsBetween, rank } from './stay-stats.component';
import { LOCALE_ID } from '@angular/core';
import localeFr from '@angular/common/locales/fr';
import { registerLocaleData } from '@angular/common';

type Stay = { id:number; title:string; description:string; startDate:string; endDate:string; maxParticipants:number; currentParticipants:number; experienceType:string; status:string; accommodationId:number; creatorId:string };
registerLocaleData(localeFr);

/** La médina du bandeau : maisons (x, largeur, hauteur, colonnes et rangées de fenêtres). */
const HOUSES=[
  {x:14,w:96,h:124,c:2,r:2,dome:false,color:'#3a1d5c'},{x:104,w:118,h:178,c:3,r:3,dome:true,color:'#452469'},{x:216,w:88,h:136,c:2,r:2,dome:false,color:'#3a1d5c'},
  {x:298,w:128,h:212,c:3,r:3,dome:true,color:'#502b78'},{x:420,w:92,h:150,c:2,r:2,dome:false,color:'#452469'},{x:506,w:64,h:236,c:1,r:3,dome:false,color:'#3a1d5c'},{x:564,w:128,h:142,c:3,r:2,dome:false,color:'#502b78'}];
const WINDOWS=HOUSES.flatMap(h=>Array.from({length:h.c*h.r},(_,i)=>[h.x+h.w/(h.c+1)*(i%h.c+1)-8,330-h.h+20+Math.floor(i/h.c)*46]));

@Component({
  selector:'app-colocation', standalone:true, imports:[CommonModule,FormsModule,IconComponent,StayStatsComponent], styleUrls:['./colocation.component.css'], providers:[{provide:LOCALE_ID,useValue:'fr-FR'}],
  templateUrl:'./colocation.component.html',
})
export class ColocationComponent implements OnInit {
  stays:Stay[]=[]; myStays:Stay[]=[]; participatingStays:Stay[]=[]; activities:any[]=[]; votes:any[]=[]; members:any[]=[]; requests:any[]=[]; accommodations:any[]=[]; accommodationsLoading=false; accommodationError=''; previewMode=false;
  myJoinRequestIds:Record<number,number>={}; myMemberStayIds:Record<number,boolean>={}; membershipsLoaded=false; myVoteChoices:Record<number,string>={}; editingStay=false; editingActivity:any=null; editingVote:any=null; matchPrefs:string[]=[]; budgetMax:number|null=null; matchResult:any=null;
  selected:Stay|null=null; tab:'stays'|'activities'|'votes'|'booking'='stays'; listMode:'discover'|'mine'|'participating'='discover'; modal=''; error=''; success=''; search=''; kind=''; dateFrom='';dateTo='';saving=false;
  kinds=['NATURE','BIEN_ETRE','CULTURE','AVENTURE','DETENTE','AUTRE'];
  stayForm:any={title:'',description:'',startDate:'',endDate:'',maxParticipants:4,experienceType:'NATURE',accommodationId:null};
  activityForm:any={title:'',day:'',time:'',location:''}; voteForm:any={title:'',deadline:'',options:[]};
  bookings:any[]=[]; rooms:any[]=[]; roomId:number|null=null; busyActivity:number|null=null;
  /** Ouvre une autre page de l'application (les factures). */
  @Output() navigate=new EventEmitter<'factures'>();
  readonly houses=HOUSES; readonly windows=WINDOWS; readonly stars=[[60,60],[150,28],[262,52],[330,18],[470,44],[545,22],[600,70],[690,110]];
  constructor(private api:ApiService,public auth:AuthService){}
  async ngOnInit(){this.previewMode=false;await Promise.all([this.load(),this.loadMine(),this.loadParticipating(),this.loadMyJoinRequests(),this.loadAccommodations()]);}
  // --- Présentation ---
  byId(_:number,s:Stay){return s.id;}
  nights(s:Stay){return nightsBetween(s.startDate,s.endDate);}
  stayCity(s:Stay):string{return this.accommodations.find(a=>Number(a.id)===Number(s.accommodationId))?.city||'';}
  stayPhoto(s:Stay,width:number){return destinationPhotoUrl(this.stayCity(s),width);}
  hideImage(event:Event){(event.target as HTMLElement).hidden=true;}
  /** Une fenêtre par place (12 au plus), allumée quand elle est prise. */
  seats(s:Stay):boolean[]{return Array.from({length:Math.min(s.maxParticipants||0,12)},(_,i)=>i<(s.currentParticipants||0));}
  get freeSeats():number[]{const free=(this.selected?.maxParticipants||0)-(this.selected?.currentParticipants||0);return Array.from({length:Math.max(0,Math.min(free,8))},(_,i)=>i);}
  initials(name?:string){return (name||'?').split(/[\s._-]+/).slice(0,2).map(x=>x[0]||'').join('').toUpperCase();}
  /** Séjours visibles, sans doublon entre les trois listes. */
  private get knownStays():Stay[]{return [...new Map([...this.stays,...this.myStays,...this.participatingStays].map(s=>[s.id,s])).values()];}
  get places(){const open=this.knownStays.filter(s=>s.status==='OPEN');return {total:open.reduce((n,s)=>n+s.maxParticipants,0),taken:open.reduce((n,s)=>n+(s.currentParticipants||0),0)};}
  isLit(index:number){const p=this.places;return p.total>0&&(index*17)%WINDOWS.length<Math.ceil(p.taken/p.total*WINDOWS.length);}
  private statsKey:unknown[]=[]; private statsCache!:StayStats;
  /** Recalculées seulement quand une des listes change ; les séjours annulés ne comptent que dans les statuts. */
  get stats():StayStats{
    const key=[this.stays,this.myStays,this.participatingStays];
    if(key.every((list,i)=>list===this.statsKey[i]))return this.statsCache;
    this.statsKey=key;
    const all=this.knownStays,kept=all.filter(s=>s.status!=='CANCELLED'),count=(status:string)=>all.filter(s=>s.status===status).length;
    const seats=kept.reduce((n,s)=>n+s.maxParticipants,0),taken=kept.reduce((n,s)=>n+(s.currentParticipants||0),0),open=this.places;
    return this.statsCache={
      figures:[
        {label:'Séjours',value:all.length,hint:`Dont ${this.myStays.length} que vous organisez`},
        {label:'Places libres',value:open.total-open.taken,hint:'Dans les séjours ouverts'},
        {label:'Taux de remplissage',value:seats?Math.round(taken/seats*100):0,unit:'%',hint:`${taken} places prises sur ${seats}`},
        {label:'Durée moyenne',value:average(kept.map(s=>this.nights(s))),unit:'nuits',hint:'Du premier au dernier jour'}],
      parts:[{label:'Ouverts',value:count('OPEN'),color:'#0a9c9e'},{label:'Complets',value:count('FULL'),color:'#7d4a9c'},{label:'Clôturés',value:count('CLOSED'),color:'#d9851a'},{label:'Terminés',value:count('COMPLETED'),color:'#3f6fd1'},{label:'Annulés',value:count('CANCELLED'),color:'#d64f6f'}],
      months:byMonth(kept.map(s=>s.startDate)),
      ranking:rank(kept.map(s=>this.experienceLabel(s.experienceType)))};
  }
  get openCount(){return this.stays.filter(s=>s.status==='OPEN').length;}
  get travelerCount(){return this.stays.reduce((n,s)=>n+(s.currentParticipants||0),0);}
  get activeVotes(){return this.votes.filter(v=>v.status==='OPEN').length;}
  get upcomingCount(){const today=new Date().toISOString().slice(0,10);return [...this.myStays,...this.participatingStays].filter(s=>s.endDate>=today&&['OPEN','FULL'].includes(s.status)).length;}
  get visibleStays(){const source=this.listMode==='mine'?this.myStays:this.listMode==='participating'?this.participatingStays:this.filteredStays;return this.listMode==='discover'?source:source;}
  get listTitle(){return this.listMode==='mine'?'Mes séjours':this.listMode==='participating'?'Séjours auxquels je participe':'Séjours à découvrir';}
  get listDescription(){return this.listMode==='mine'?'Les séjours dont vous êtes l’organisateur.':this.listMode==='participating'?'Les séjours où votre demande a été acceptée.':'Trouvez un groupe ou créez votre prochain séjour.';}
  get emptyTitle(){return this.listMode==='mine'?'Vous n’organisez encore aucun séjour.':this.listMode==='participating'?'Vous ne participez pas encore à un séjour.':'Aucun séjour ne correspond à ces filtres.';}
  get emptyDescription(){return this.listMode==='mine'?'Créez un séjour pour inviter des participants.':this.listMode==='participating'?'Explorez les séjours ouverts et envoyez une demande.':'Essayez d’autres filtres ou créez le premier séjour.';}
  get pendingRequestsCount(){return this.requests.length;}
  get isOwner(){return !!this.selected&&String(this.selected.creatorId)===String(this.auth.userId);}
  get myPlanningStays(){const today=new Date().toISOString().slice(0,10);return this.myStays.filter(s=>String(s.creatorId)===String(this.auth.userId)&&['OPEN','FULL'].includes(s.status)&&s.endDate>=today);}
  get isTraveler(){return this.auth.hasRole('VOYAGEUR_ETUDIANT');}
  /** L'administrateur consulte les séjours sans en organiser. */
  get canCreate(){return this.previewMode||this.isTraveler||this.auth.hasRole('PROPRIETAIRE');}
  get isMember(){return !!this.selected&&this.members.some(m=>String(m.userId)===String(this.auth.userId)&&m.membershipStatus==='ACCEPTED');}
  isActivityParticipant(a:any){return (a.participants||[]).some((p:any)=>String(p.userId)===String(this.auth.userId));}
  get planningOpen(){return !!this.selected&&['OPEN','FULL','CLOSED'].includes(this.selected.status);}
  /** Jours proposés pour une activité : ceux du séjour, sans les jours déjà passés. */
  get stayDays():string[]{
    if(!this.selected)return [];
    const days:string[]=[],today=this.localDay(new Date()),day=new Date(this.selected.startDate+'T12:00:00');
    for(;this.localDay(day)<=this.selected.endDate;day.setDate(day.getDate()+1))if(this.localDay(day)>=today)days.push(this.localDay(day));
    return days;
  }
  private localDay(d:Date){return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;}
  get today(){return this.localDay(new Date());}
  /** Pourquoi cette personne ne peut pas voter, ou une chaîne vide si elle peut. */
  voteBlock(v:any):string{
    if(v.status==='CANCELLED')return 'Ce vote est annulé.';
    if(v.status!=='OPEN'||new Date(v.deadline)<=new Date())return 'Ce vote est terminé.';
    if(!this.planningOpen)return 'Le séjour n’est plus actif : les votes sont arrêtés.';
    return this.isTraveler&&this.isMember?'':'Seuls les voyageurs du groupe peuvent voter.';
  }
  get isBookingOwner(){return this.isOwner&&this.isTraveler;}
  isActiveBooking(b:any){return ['PENDING','CONFIRMED'].includes(b.status);}
  bookingLabel(value:string){return ({PENDING:'En attente',CONFIRMED:'Confirmée',REJECTED:'Refusée par le propriétaire',CANCELLED:'Annulée'} as Record<string,string>)[value]||value;}
  invoiceLabel(value?:string){return ({ISSUED:'À payer',PAID:'Payée',CANCELLED:'Annulée'} as Record<string,string>)[value||'']||'En préparation';}
  displayUserName(userId:string){return this.members.find(m=>String(m.userId)===String(userId))?.displayName||'Voyageur';}
  get availableAccommodations(){return this.accommodations.filter(a=>!a.status||a.status.toUpperCase()==='ACTIVE');}
  get selectedAccommodation(){return this.accommodations.find(a=>Number(a.id)===Number(this.stayForm.accommodationId));}
  get detailAccommodation(){return this.accommodations.find(a=>Number(a.id)===Number(this.selected?.accommodationId));}
  experienceLabel(value:string){return ({NATURE:'Nature',BIEN_ETRE:'Bien-être',CULTURE:'Culture',AVENTURE:'Aventure',DETENTE:'Détente',AUTRE:'Autre'} as Record<string,string>)[value]||value;}
  statusLabel(value:string){return ({OPEN:'Ouvert',FULL:'Complet',COMPLETED:'Terminé',CLOSED:'Clôturé',CANCELLED:'Annulé',PENDING:'En attente',APPROVED:'Acceptée',REJECTED:'Refusée'} as Record<string,string>)[value]||value;}
  togglePreference(value:string){this.matchPrefs=this.matchPrefs.includes(value)?this.matchPrefs.filter(x=>x!==value):[...this.matchPrefs,value].slice(0,10);}
  get tabTitle(){return this.tab==='stays'?(this.selected?'Détail du séjour':'Séjours partagés'):this.tab==='activities'?'Activités du groupe':this.tab==='votes'?'Votes du groupe':'Réservation du groupe';}
  get filteredStays(){return this.stays.filter(s=>(!this.kind||s.experienceType===this.kind)&&s.title.toLowerCase().includes(this.search.toLowerCase())&&(!this.dateFrom||s.endDate>=this.dateFrom)&&(!this.dateTo||s.startDate<=this.dateTo));}
  async refreshAll(){await Promise.all([this.load(),this.loadMine(),this.loadParticipating(),this.loadMyJoinRequests()]);if(this.selected)await this.select(this.selected);}
  async switchList(mode:'discover'|'mine'|'participating'){this.listMode=mode;this.selected=null;this.tab='stays';this.modal='';this.error='';if(mode==='mine')await this.loadMine();if(mode==='participating')await this.loadParticipating();}
  backToList(){this.selected=null;this.modal='';this.tab='stays';this.members=[];this.activities=[];this.votes=[];this.bookings=[];this.error='';}
  backToStay(){this.modal='';this.tab='stays';}
  async load(){this.error='';this.membershipsLoaded=false;try{const q=new URLSearchParams({page:'0',size:'100'});if(this.kind)q.set('experienceType',this.kind);if(this.dateFrom)q.set('dateFrom',this.dateFrom);if(this.dateTo)q.set('dateTo',this.dateTo);const r=await this.api.get<any>('/api/v1/shared-stays?'+q);this.stays=r?.items??[];this.membershipsLoaded=true;}catch(e){this.stays=[];this.membershipsLoaded=true;this.fail(e,'Impossible de charger les séjours. Vérifiez le service Colocation.');}}
  async loadMine(){if(!this.canCreate){this.myStays=[];return;}try{const r=await this.api.get<any>('/api/v1/shared-stays/mine?page=0&size=100');this.myStays=r?.items??[];}catch{this.myStays=[];}}
  async loadParticipating(){if(!this.isTraveler){this.participatingStays=[];return;}try{const r=await this.api.get<any>('/api/v1/shared-stays/participating?page=0&size=100');this.participatingStays=r?.items??[];this.myMemberStayIds=Object.fromEntries(this.participatingStays.map(s=>[s.id,true]));}catch{this.participatingStays=[];}}
  async loadMyJoinRequests(){if(!this.isTraveler)return;try{const rows=await this.api.get<any[]>('/api/v1/join-requests/mine');this.myJoinRequestIds=Object.fromEntries((rows||[]).map(r=>[Number(r.sharedStayId),Number(r.id)]));}catch{this.myJoinRequestIds={};}}
  async select(s:Stay){this.selected=s;this.tab='stays';this.modal='';this.error='';this.success='';this.matchResult=null;this.roomId=null;this.activities=[];this.votes=[];this.bookings=[];if(this.previewMode){await this.loadGroup();return;}try{this.selected=await this.api.get<Stay>('/api/v1/shared-stays/'+s.id);}catch{}try{this.members=await this.api.get<any[]>('/api/v1/shared-stays/'+s.id+'/members');}catch{this.members=[];}await this.loadGroup();}
  async switchTab(t:'stays'|'activities'|'votes'|'booking'){if(!this.selected){this.fail(null,'Ouvrez d’abord un séjour pour consulter son espace.');return;}this.tab=t;this.modal='';if(t==='stays')return;await this.loadGroup();}
  async loadGroup(){if(!this.selected)return;if(!this.previewMode&&!this.isOwner&&!this.isMember){this.activities=[];this.votes=[];this.bookings=[];return;}try{const id=this.selected.id,shown=new Set(this.activities.filter(a=>a.showParticipants).map(a=>a.id));const [activities,votes,bookings]=await Promise.all([this.api.get<any[]>('/api/v1/activities?sharedStayId='+id),this.api.get<any[]>('/api/v1/votes?sharedStayId='+id),this.api.get<any[]>('/api/v1/shared-stays/'+id+'/reservations')]);if(this.selected?.id!==id)return;
    activities.forEach(a=>a.showParticipants=shown.has(a.id));votes.forEach(v=>{v.choice=v.myChoice;v.result=this.votes.find(x=>x.id===v.id)?.result;});this.activities=activities;this.votes=votes;this.bookings=bookings;if(this.tab==='booking')await this.loadRooms();}catch(e){this.fail(e,'Impossible de charger les informations du séjour.');}}
  openStay(stay?:Stay){this.editingStay=!!stay;this.stayForm=stay?{...stay}:{title:'',description:'',startDate:'',endDate:'',maxParticipants:4,experienceType:'NATURE',accommodationId:null};this.modal='stay';if(!this.accommodations.length)void this.loadAccommodations();}
  async loadAccommodations(){this.accommodationsLoading=true;this.accommodationError='';try{const result=await this.api.get<any>('/api/accommodations');this.accommodations=Array.isArray(result)?result:(result?.items||[]);if(this.editingStay&&this.stayForm.accommodationId&&!this.accommodations.some(a=>Number(a.id)===Number(this.stayForm.accommodationId))){const current=await this.api.get<any>('/api/accommodations/'+this.stayForm.accommodationId);this.accommodations=[current,...this.accommodations];}}catch{this.accommodations=[];this.accommodationError='Impossible de charger les hébergements réels. Vérifiez que le service Hébergements est disponible.';}finally{this.accommodationsLoading=false;}}
  async createStay(){this.saving=true;try{const payload={title:this.stayForm.title,description:this.stayForm.description,startDate:this.stayForm.startDate,endDate:this.stayForm.endDate,maxParticipants:Number(this.stayForm.maxParticipants),experienceType:this.stayForm.experienceType,accommodationId:Number(this.stayForm.accommodationId)};let saved:Stay|undefined;if(this.previewMode){if(this.editingStay){this.stays=this.stays.map(s=>s.id===this.stayForm.id?{...s,...payload}:s);saved=this.stays.find(s=>s.id===this.stayForm.id);this.success='Séjour modifié en mode démo.';}else{saved={...payload,id:Date.now(),currentParticipants:1,status:'OPEN',creatorId:String(this.auth.userId)};this.stays.unshift(saved);this.myStays.unshift(saved);this.success='Séjour créé en mode démo.';}}else if(this.editingStay){saved=await this.api.put<Stay>('/api/v1/shared-stays/'+this.stayForm.id,payload);this.success='Séjour modifié.';}else{saved=await this.api.post<Stay>('/api/v1/shared-stays',payload);this.success='Séjour créé.';}this.modal='';await Promise.all([this.load(),this.loadMine()]);if(saved){this.selected=saved;await this.select(saved);}}catch(e){this.fail(e,'Enregistrement impossible. Vérifiez les champs et vos droits.');}finally{this.saving=false;}}
  async join(s:Stay){if(this.previewMode){this.myJoinRequestIds[s.id]=Date.now();this.success='Demande de participation envoyée en mode démo.';return;}try{const request=await this.api.post<any>('/api/v1/shared-stays/'+s.id+'/join-requests',{});this.myJoinRequestIds[s.id]=request?.id;this.success='Demande envoyée à l’organisateur.';}catch(e){this.fail(e,'La demande ne peut pas être envoyée.');}}
  async cancelJoinRequest(s:Stay){const id=this.myJoinRequestIds[s.id];if(!id)return;if(this.previewMode){delete this.myJoinRequestIds[s.id];this.success='Demande annulée en mode démo.';return;}try{await this.api.delete('/api/v1/join-requests/'+id);delete this.myJoinRequestIds[s.id];this.success='Demande annulée.';}catch(e){this.fail(e,'Annulation de la demande impossible.');}}
  async leaveStay(){if(!this.selected)return;if(this.previewMode){this.members=this.members.filter(m=>m.userId!==this.auth.userId);this.success='Vous avez quitté le groupe dans la démonstration.';return;}try{await this.api.delete('/api/v1/shared-stays/'+this.selected.id+'/membership');this.members=this.members.filter(m=>m.userId!==this.auth.userId);this.success='Vous avez quitté le groupe.';await this.load();}catch(e){this.fail(e,'Impossible de quitter ce séjour.');}}
  async status(status:'CLOSED'|'CANCELLED'){if(!this.selected)return;if(this.previewMode){const updated={...this.selected,status};this.selected=updated;this.stays=this.stays.filter(s=>s.id!==updated.id);this.myStays=this.myStays.map(s=>s.id===updated.id?updated:s);this.success=status==='CANCELLED'?'Séjour annulé dans la démonstration.':'Séjour clôturé dans la démonstration.';return;}try{const id=this.selected.id;const updated=await this.api.patch<Stay>('/api/v1/shared-stays/'+id+'/status',{status});this.selected=updated;this.myStays=this.myStays.map(s=>s.id===id?updated:s);this.stays=this.stays.filter(s=>s.id!==id);this.success=status==='CANCELLED'?'Séjour annulé.':'Séjour clôturé.';this.error='';}catch(e){this.fail(e,'Modification du statut impossible. Vérifiez que vous êtes l’organisateur.');}}
  async manageRequests(s:Stay){this.selected=s;this.tab='stays';if(this.previewMode){this.requests=[{id:1,userId:'nermine.karoui',requestedAt:new Date().toISOString()},{id:2,userId:'amine.benali',requestedAt:new Date().toISOString()}];this.modal='requests';return;}try{this.requests=await this.api.get<any[]>('/api/v1/shared-stays/'+s.id+'/join-requests?status=PENDING');this.modal='requests';}catch(e){this.fail(e,'Impossible de charger les demandes.');}}
  async decide(r:any,decision:'APPROVE'|'REJECT'){if(this.previewMode){this.requests=this.requests.filter(x=>x.id!==r.id);if(decision==='APPROVE'&&this.selected)this.selected.currentParticipants++;this.success=decision==='APPROVE'?'Demande acceptée dans la démonstration.':'Demande refusée dans la démonstration.';return;}try{await this.api.patch('/api/v1/join-requests/'+r.id,{decision});this.requests=this.requests.filter(x=>x.id!==r.id);await Promise.all([this.load(),this.loadMine(),this.loadParticipating()]);if(this.selected){try{this.members=await this.api.get<any[]>('/api/v1/shared-stays/'+this.selected.id+'/members');this.selected=await this.api.get<Stay>('/api/v1/shared-stays/'+this.selected.id);}catch{}await this.loadGroup();}this.success=decision==='APPROVE'?'Demande acceptée : le participant a maintenant accès au groupe.':'Demande refusée.';}catch(e){this.fail(e,'Action impossible.');}}
  get activityTargetStay(){return this.selected;}
  openActivity(activity?:any){if(!this.selected||!this.isOwner)return;this.editingActivity=activity||null;this.activityForm=activity?{title:activity.title,location:activity.location,day:String(activity.activityDate).slice(0,10),time:String(activity.activityDate).slice(11,16)}:{title:'',location:'',day:'',time:'10:00'};if(!this.stayDays.includes(this.activityForm.day))this.activityForm.day=this.stayDays[0]||'';this.modal='activity';}
  async createActivity(){const stay=this.selected;if(!stay||!this.isOwner){this.fail(null,'Seul l’organisateur peut ajouter une activité à ce séjour.');return;}this.saving=true;const payload={title:this.activityForm.title,activityDate:this.activityForm.day+'T'+this.activityForm.time+':00',location:this.activityForm.location,sharedStayId:stay.id};try{if(this.editingActivity)await this.api.put('/api/v1/activities/'+this.editingActivity.id,payload);else await this.api.post('/api/v1/activities',payload);this.modal='';this.editingActivity=null;this.success='Activité enregistrée pour « '+stay.title+' ».';await this.loadGroup();}catch(e){this.fail(e,'Enregistrement de l’activité impossible.');}finally{this.saving=false;}}
  async joinActivity(a:any){await this.setParticipation(a,true);}
  async leaveActivity(a:any){await this.setParticipation(a,false);}
  /** Un seul clic : le bouton est bloqué pendant l'envoi, puis change tout de suite. */
  private async setParticipation(a:any,join:boolean){
    if(this.busyActivity!==null)return;
    this.busyActivity=a.id;
    try{
      if(join)await this.api.post('/api/v1/activities/'+a.id+'/participants',{});else await this.api.delete('/api/v1/activities/'+a.id+'/participants/me');
      const others=(a.participants||[]).filter((p:any)=>String(p.userId)!==String(this.auth.userId));
      a.participants=join?[...others,{userId:this.auth.userId}]:others;
      this.error='';this.success=join?'Vous participez à cette activité.':'Inscription annulée.';
    }catch(e){this.fail(e,join?'Inscription impossible.':'Désinscription impossible.');}
    finally{this.busyActivity=null;}
  }
  toggleParticipants(a:any){a.showParticipants=!a.showParticipants;}
  async deleteActivity(a:any){if(this.previewMode){this.activities=this.activities.filter(x=>x.id!==a.id);this.success='Activité supprimée en mode démo.';return;}try{await this.api.delete('/api/v1/activities/'+a.id);await this.loadGroup();}catch(e){this.fail(e,'Suppression impossible.');}}
  get voteTargetStay(){return this.selected;}
  openVote(vote?:any){if(!this.selected||!this.isOwner)return;this.editingVote=vote||null;this.voteForm=vote?{...vote,sharedStayId:this.selected.id,deadline:String(vote.deadline).slice(0,10),options:(vote.options||[]).map((text:string)=>({text}))}:{title:'',deadline:this.selected.startDate>this.today?this.selected.startDate:this.today,options:[{text:''},{text:''}],sharedStayId:this.selected.id};this.modal='vote';}
  addOption(){this.voteForm.options.push({text:''});}
  removeOption(i:number){this.voteForm.options.splice(i,1);}
  async createVote(){const stay=this.selected;if(!stay||!this.isOwner){this.fail(null,'Seul l’organisateur peut créer un vote pour ce séjour.');return;}const options=[...new Set(this.voteForm.options.map((x:any)=>x.text.trim()).filter(Boolean))];if(options.length<2){this.fail(null,'Ajoutez au moins deux options différentes.');return;}const payload={sharedStayId:stay.id,title:this.voteForm.title,deadline:String(this.voteForm.deadline).slice(0,10)+'T23:59:00',options};this.saving=true;try{if(this.editingVote)await this.api.put('/api/v1/votes/'+this.editingVote.id,payload);else await this.api.post('/api/v1/votes',payload);this.modal='';this.editingVote=null;this.success='Vote enregistré pour « '+stay.title+' ».';await this.loadGroup();}catch(e){this.fail(e,'Enregistrement du vote impossible.');}finally{this.saving=false;}}
  async cast(v:any,option:string){if(this.previewMode){this.myVoteChoices[v.id]=option;v.choice=option;v.result={totalBallots:4,results:{[option]:2,[v.options.find((x:string)=>x!==option)||option]:2}};this.success='Votre choix est enregistré dans la démonstration.';return;}try{await this.api.put('/api/v1/votes/'+v.id+'/ballot',{option});this.myVoteChoices[v.id]=option;this.success='Votre choix est enregistré.';await this.loadGroup();}catch(e){this.fail(e,'Vote impossible.');}}
  async results(v:any){if(this.previewMode){v.result=v.result||{totalBallots:3,results:{[v.options[0]]:2,[v.options[1]||v.options[0]]:1}};return;}try{v.result=await this.api.get<any>('/api/v1/votes/'+v.id+'/results');}catch(e){this.fail(e,'Résultats indisponibles.');}}
  voteCount(v:any,option:string):number{return Number(v?.result?.results?.[option]||0);}
  votePercentage(v:any,option:string):number{const total=Number(v?.result?.totalBallots||0);return total>0?Math.round(this.voteCount(v,option)*100/total):0;}
  async closeVote(v:any){if(this.previewMode){v.status='CLOSED';this.success='Vote clôturé en mode démo.';return;}try{await this.api.patch('/api/v1/votes/'+v.id+'/status',{status:'CLOSED'});await this.loadGroup();}catch(e){this.fail(e,'Clôture impossible.');}}
  async deleteVote(v:any){if(this.previewMode){this.votes=this.votes.filter(x=>x.id!==v.id);this.success='Vote supprimé en mode démo.';return;}try{await this.api.delete('/api/v1/votes/'+v.id);this.success='Vote annulé.';await this.loadGroup();}catch(e){this.fail(e,'Annulation du vote impossible.');}}
  async loadRooms(){if(!this.selected||!this.isBookingOwner)return;try{const rooms=await this.api.get<any[]>('/api/rooms');this.rooms=(rooms||[]).filter(r=>Number(r.accommodationId)===Number(this.selected?.accommodationId)&&r.status==='DISPONIBLE');}catch{this.rooms=[];}if(!this.rooms.some(r=>r.id===this.roomId))this.roomId=this.rooms[0]?.id??null;}
  async bookRoom(){
    if(!this.selected||!this.roomId||this.saving)return;
    this.saving=true;
    try{await this.api.post('/api/v1/shared-stays/'+this.selected.id+'/reservations',{roomId:this.roomId});this.error='';this.success='Réservation demandée pour le groupe. La facture arrive dans quelques secondes.';await this.loadGroup();setTimeout(()=>void this.loadGroup(),3000);}
    catch(e){this.fail(e,'Réservation impossible.');}
    finally{this.saving=false;}
  }
  async cancelBooking(b:any){
    if(!this.selected||this.saving)return;
    this.saving=true;
    try{await this.api.patch('/api/v1/shared-stays/'+this.selected.id+'/reservations/'+b.reservationId+'/cancel',{});this.error='';this.success='Réservation du groupe annulée.';await this.loadGroup();setTimeout(()=>void this.loadGroup(),2000);}
    catch(e){this.fail(e,'Annulation impossible.');}
    finally{this.saving=false;}
  }
  async calculateMatch(){if(!this.selected)return;const budget=this.budgetMax===null?null:Number(this.budgetMax);if(!this.matchPrefs.length&&budget===null){this.fail(null,'Choisissez au moins une préférence ou renseignez votre budget.');return;}if(this.previewMode){const accommodation=this.accommodations.find(a=>Number(a.id)===Number(this.selected?.accommodationId));const price=Number(accommodation?.pricePerNight);const capacity=Number(this.selected.maxParticipants);const estimate=capacity>0&&Number.isFinite(price)?price/capacity:null;const preferenceProvided=this.matchPrefs.length>0;const budgetProvided=budget!==null;const experienceMatches=this.matchPrefs.includes(this.selected.experienceType);const budgetFit=budgetProvided&&estimate!==null?Math.min(100,Math.max(0,budget/estimate*100)):0;const score=preferenceProvided&&budgetProvided?Math.round((experienceMatches?60:0)+budgetFit*.4):preferenceProvided?(experienceMatches?100:0):Math.round(budgetFit);const reasons:string[]=[];if(preferenceProvided)reasons.push(experienceMatches?'Type de séjour compatible (60 % du score)':'Type de séjour non compatible (0 % sur ce critère)');if(budgetProvided)reasons.push(estimate===null?'Prix par personne indisponible':budgetFit>=100?'Budget adapté : environ '+estimate.toFixed(2)+' TND/personne/nuit':'Budget partiellement adapté : environ '+estimate.toFixed(2)+' TND/personne/nuit');this.matchResult={sharedStayId:this.selected.id,score,reasons};return;}try{this.matchResult=await this.api.post<any>('/api/v1/matching/calculate',{sharedStayId:this.selected.id,preferences:this.matchPrefs,budgetMax:budget});}catch(e){this.fail(e,'Calcul de compatibilité impossible.');}}
  closeModal(){this.modal='';if(this.selected&&this.tab==='stays')this.error='';}
  private fail(e:any,message:string){this.error=e?.error?.message||message;this.success='';}
}
