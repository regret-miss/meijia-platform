import type {BaseModel,ViewerManifest} from '@nail/experience-viewer';
import {requestClient} from '#/api/request';
export interface ExperienceDesign {designId:string;title:string;posterUrl:string}
export interface SourceRegion {confirmed:true;points:[number,number][]}
export interface ExperienceInput {designId:string;baseModel:BaseModel;material:string;enhancementPolicy:string;sourceRegion?:SourceRegion}
export interface ExperienceTask {taskId:string;designId:string;status:string;message:string;progress:number;quickAssetId?:string;enhancedAssetId?:string;canRetry:boolean;configuration:ExperienceInput;createdAt:string}
export interface ExperienceAsset {assetId:string;assetType:string;reviewStatus:string}
const root='/nail/experience-3d';
export const experienceApi={
  designs:()=>requestClient.get<ExperienceDesign[]>(`${root}/designs`),
  list:()=>requestClient.get<ExperienceTask[]>(`${root}/tasks`),
  create:(input:ExperienceInput,key:string)=>requestClient.post<ExperienceTask>(`${root}/tasks`,input,{headers:{'X-Request-Id':key}}),
  retry:(id:string,reason:string)=>requestClient.post<ExperienceTask>(`${root}/tasks/${id}/retry`,{reason}),
  assets:(id:string)=>requestClient.get<ExperienceAsset[]>(`${root}/tasks/${id}/assets`),
  manifest:(id:string,review=false)=>requestClient.get<ViewerManifest>(`${root}/assets/${id}/${review?'review-manifest':'viewer-manifest'}`),
  review:(id:string,approved:boolean,note:string)=>requestClient.post(`${root}/assets/${id}/review`,{approved,note}),
  stats:(days:number)=>requestClient.get<Record<string,unknown>[]>(`${root}/statistics`,{params:{days}}),
  audit:(id:string)=>requestClient.get<Record<string,unknown>[]>(`${root}/tasks/${id}/audit`),
  grant:(design:string,consumer:string)=>requestClient.post(`${root}/designs/${design}/customers/${consumer}`),
};
