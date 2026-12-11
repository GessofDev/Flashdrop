import type { Data, Snapshot, User } from "../src/v1/model.ts";
import type { Store } from "./database.ts";
import { terminal } from "./commands.ts";

export function projectSnapshot(store: Store, data: Data, revision: number, user: User, now: number, demoMode: boolean): Snapshot {
  const metrics = {
    orders:data.orders.length,
    active:data.orders.filter(order=>!terminal(order)).length,
    incidents:data.incidents.filter(item=>!["resuelto","cerrado"].includes(item.status)).length,
    approvedRefunds:data.refunds.filter(item=>item.status==="aprobado_pendiente_pasarela").reduce((sum,item)=>sum+item.amount,0),
    paidPayouts:data.payouts.filter(item=>item.status==="pago_registrado").reduce((sum,item)=>sum+item.amount,0),
  };
  const empty = {
    orders:[], incidents:[], participants:[], refunds:[], payouts:[], pins:[],
    adjustments:[], settlements:[], campaigns:[], courtesies:[],
  };
  if(user.role==="analisis") return {...empty,revision,user,metrics,serverTime:now,demoMode,users:[],audit:[]};

  const snapshot: Snapshot = {
    ...data, revision,user,metrics,serverTime:now,demoMode,
    orders:data.orders.map(order=>({...order,delayMinutes:Math.max(0,Math.floor((now-order.etaAt)/60_000))})),
    users:user.role==="admin"?store.userRows():[],
    audit:["admin","supervision"].includes(user.role)?store.auditRows():[],
  };
  if(user.role!=="admin") {
    snapshot.participants=data.participants.map(item=>({
      id:item.id,type:item.type,name:item.name,rut:item.rut,zone:item.zone,status:item.status,criticality:item.criticality,
      phoneMasked:item.phoneMasked,documents:[],rating:item.rating,completedDeliveries:item.completedDeliveries,
      slaRate:item.slaRate,settlementAccount:"",pendingAmountClp:0,
    }));
    snapshot.campaigns=[];
  }
  if(user.role==="atencion") {
    snapshot.participants=[];snapshot.payouts=[];snapshot.pins=[];snapshot.adjustments=[];snapshot.settlements=[];
  }
  if(user.role==="operaciones") {
    snapshot.courtesies=[];snapshot.adjustments=[];snapshot.settlements=[];
  }
  if(user.role==="finanzas") {
    snapshot.incidents=[];snapshot.pins=[];snapshot.courtesies=[];
    snapshot.participants=snapshot.participants.map(item=>({...item,phoneMasked:""}));
    snapshot.orders=data.orders.map(order=>({
      id:order.id,criticality:order.criticality,criticalityReason:"",status:order.status,stage:order.stage,
      createdAt:order.createdAt,zone:order.zone,etaAt:order.etaAt,etaOriginal:order.etaOriginal,
      etaEstimated:order.etaEstimated,delayMinutes:Math.max(0,Math.floor((now-order.etaAt)/60_000)),
      searchStartedAt:null,extensionAccepted:false,arrivalAt:null,contacts:[],sample:order.sample,
      merchant:{name:order.merchant.name,rut:order.merchant.rut,address:"",phone:"",prepTimeAvg:0},
      customer:{name:"Cliente",phone:"",address:"",pinRequired:true},
      financials:{foodSubtotal:order.financials.foodSubtotal,deliveryFee:order.financials.deliveryFee,
        serviceFee:order.financials.serviceFee,tip:0,totalClp:order.financials.totalClp,paymentMethod:"Registro financiero",cardMasked:""},
      items:[],timeline:[],diagnosis:{problemSummary:"",rootCause:"",impactSummary:"",suggestedResolution:"",trafficDelay:false},
    }));
    snapshot.refunds=data.refunds.map(item=>({...item,reason:"Devolución documentada en el expediente de soporte."}));
  }
  return snapshot;
}
