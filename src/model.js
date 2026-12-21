const aliases=[['курица','курка','куркою','куряче','курячий','куряч'],['яйца','яйцо','яйце','яйця','яєць'],['творог','кисломолочний сир','сир кисломолочний'],['тыква','гарбуз','гарбузов'],['мука','борошно'],['молоко','молока'],['картофель','картошка','картопля','картоплян'],['морковь','морква','морквян','морквяно'],['яблоко','яблоки','яблуко','яблуч'],['грибы','грибами','гриби','шампиньоны','шампіньйони'],['рыба','риба','лосось','сьомга','сьомгою','тунець','тунцем'],['сыр','сир','сиру'],['кабачок','кабачки','кабачков'],['овощи','овочі','овочами','овочев'],['сливочное масло','масло вершкове'],['масло растительное','олія'],['гречка','гречана'],['лук','цибуля'],['говядина','яловичина'],['свинина','свиняча'],['вафли','вафлі'],['блины','млинці','млинцев'],['оладьи','оладки'],['запеканка','запіканка'],['пирог','пиріг'],['печенье','печиво'],['шоколад','шоколадно'],['чизкейк','чиз','чизкейк'],['сметана','сметани'],['мёд','мед']];
export const normal=s=>String(s??'').toLocaleLowerCase('ru').replace(/ё/g,'е').replace(/[’ʼ']/g,'').trim();
export const variants=s=>{let n=normal(s);return [...new Set([n,...aliases.filter(a=>a.some(x=>normal(x)===n)).flat().map(normal)])]};
export const ingredientNames=r=>r.ingredients.filter(x=>x.includes(' — ')).map(x=>x.split(' — ')[0].trim());
export const hasProduct=(r,p)=>variants(p).some(v=>v&&ingredientNames(r).some(x=>normal(x).includes(v)));
export const isSearchMatch=(r,q)=>normal(q).split(/\s+/).filter(Boolean).every(w=>variants(w).some(v=>normal([r.title,r.category,...r.ingredients].join(' ')).includes(v)));
export const matchRatio=(r,p)=>p.length?p.filter(x=>hasProduct(r,x)).length/p.length:0;
export const availableRatio=(r,p)=>{const a=ingredientNames(r);return a.length?a.filter(x=>p.some(y=>variants(y).some(v=>normal(x).includes(v)))).length/a.length:0};
export const isMassBasis=r=>r.basis==='100g'||(r.basis==='mass'&&Number.isFinite(r.basisGrams)&&r.basisGrams>0);
export const baseAmount=r=>r.basis==='100g'?100:r.basis==='mass'&&r.basisGrams>0?r.basisGrams:1;
export const scaledNutrition=(r,amount)=>r.basis!=='unknown'&&Number.isFinite(amount)&&amount>0?Object.fromEntries(Object.entries(r.nutrition||{}).map(([k,v])=>[k,v==null?null:Math.round(v*amount/baseAmount(r)*10)/10])):r.nutrition;
export const nutritionForBasis=(r,basis)=>basis==='100g'?(isMassBasis(r)?scaledNutrition(r,100):null):basis===r.basis?r.nutrition:null;
export const filterRecipes=(rs,f)=>rs.filter(r=>{const n=nutritionForBasis(r,f.nutritionBasis||'100g')||{};return (!f.category||r.category===f.category)&&(!f.book||r.book===f.book||r.alsoBooks?.includes(f.book))&&(!f.fav||f.favorites.includes(r.id))&&(!f.max||(n.kcal!=null&&n.kcal<=f.max))&&(!f.min||(n.kcal!=null&&n.kcal>=f.min))&&(!f.protein||(n.protein!=null&&n.protein>=f.protein))&&(!f.exclude||!f.exclude.some(p=>hasProduct(r,p)))&&(!f.products.length||(f.strict?f.products.every(p=>hasProduct(r,p)):f.products.some(p=>hasProduct(r,p))))});
// Search all words (including partial prefixes and equivalent Russian/Ukrainian product names).
export const matchesText=(text,q)=>normal(q).split(/\s+/).filter(Boolean).every(w=>variants(w).some(v=>normal(text).includes(v)));
export const suggestProducts=(names,q,limit=12)=>{
 const term=normal(q); if(!term)return [];
 return [...new Map(names.map(x=>[normal(x),x])).values()].filter(x=>matchesText(x,term)).sort((a,b)=>{
 const rank=x=>normal(x)===term?0:normal(x).startsWith(term)?1:2;
 return rank(a)-rank(b)||a.localeCompare(b,'uk');
 }).slice(0,limit);
};

export function pantryCoverage(r,p){const a=[...new Map(ingredientNames(r).map(x=>[normal(x),x])).values()];const present=a.filter(x=>p.some(y=>variants(y).some(v=>normal(x).includes(v))));return {total:a.length,have:present.length,missing:a.filter(x=>!present.includes(x))}}
export const pantryMatches=(r,p,mode)=>p.length>0&&(mode==='all'?p.every(x=>hasProduct(r,x)):mode==='complete'?pantryCoverage(r,p).total>0&&pantryCoverage(r,p).missing.length===0:p.some(x=>hasProduct(r,x)));
export function sortRecipes(rs,kind,basis,views={}){
 if(!kind||kind==='default')return rs;
 const val=r=>kind==='time'?(r.minutes||null):kind==='simple'?new Set(ingredientNames(r).map(normal)).size:kind==='popular'?Number(views[r.id])||0:kind==='protein'?nutritionForBasis(r,basis)?.protein:nutritionForBasis(r,basis)?.kcal;
 return [...rs].sort((a,b)=>{if(kind==='name')return a.title.localeCompare(b.title,'uk');const x=val(a),y=val(b);if(x==null)return y==null?0:1;if(y==null)return -1;return ['kcal-desc','protein','popular'].includes(kind)?y-x:x-y})
}

// Portion-based recipes scale both ingredients and nutrition; mass-based recipes need a declared finished yield to link them.
export const portionLinked=r=>r?.basis==='serving'||r?.basis==='recipe';
export const clampRecipeAmount=(r,value)=>Math.min(portionLinked(r)?100:10000,Math.max(portionLinked(r)?.5:1,Number(value)||baseAmount(r)));
export const recipeAmountState=(r,amount,factor=1)=>({amount:clampRecipeAmount(r,amount),factor:portionLinked(r)?clampRecipeAmount(r,amount):Math.min(10,Math.max(.5,Number(factor)||1))});
export function scaleIngredient(line,factor){if(factor===1||!Number.isFinite(factor)||factor<=0)return line;return line.replace(/( — )(\d+(?:[.,]\d+)?(?:\/\d+)?)(?:\s*([-–])\s*(\d+(?:[.,]\d+)?(?:\/\d+)?))?(\s*(?:кг|мл|шт\.?|ч\.\s*л\.?|ст\.\s*л\.?|г|л|лист(?:и|ів)?|склян(?:ка|ки|ок))(?=\s|$|[.,]))/u,(_,prefix,a,dash,b,unit)=>{const num=x=>{let [n,d]=x.replace(',','.').split('/').map(Number);return Math.round((d?n/d:n)*factor*100)/100};return prefix+num(a)+(dash?dash+num(b):'')+unit})}
