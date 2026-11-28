import {RequestMock} from 'testcafe';

// UI regression only. Real Catalog/Venue integration is g3-live.test.js.
export const publicCatalogFixture=RequestMock()
 .onRequestTo(/\/api\/v1\/movies\?.*$/)
 .respond({items:[],total:0,page:0,size:20},200,{'content-type':'application/json'})
 .onRequestTo(/\/api\/v1\/(locations|genres)$/)
 .respond([],200,{'content-type':'application/json'});
