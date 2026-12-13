const $ = id => document.getElementById(id);
const sections = {
    drivers: {title:'Водители', search:'ФИО', fields:[['name','ФИО','text',100]]},
    cars: {title:'Автомобили и техническое обслуживание', search:'Модель / госномер', related:'drivers', fields:[
        ['model','Марка и модель','text',80],['plate','Госномер (1234 АВ-7)','text',12],['year','Год выпуска','number'],
        ['mileage','Пробег, км','number'],['last','Последнее ТО','date'],['next','Следующее ТО','date'],['driver','Водитель','drivers']]},
    fines: {title:'Штрафы', search:'Причина / госномер', related:'cars', fields:[['car','Автомобиль','cars'],['date','Дата','date'],['amount','Сумма, BYN','decimal'],['reason','Причина','text',250]]},
    fuel: {title:'Расходы на топливо', search:'Госномер', related:'cars', fields:[['car','Автомобиль','cars'],['date','Дата','date'],['liters','Литры','decimal'],['cost','Стоимость, BYN','decimal']]}
};
let section = 'summary', version = 0;
async function request(url, options) {
    const response = await fetch(url, options), text = await response.text();
    if (!response.ok) throw new Error(text);
    return text;
}
function report(text, error=false) { $('message').hidden=!text; $('message').textContent=text; $('message').className=error?'error':'ok'; }
function resetEdit() { $('edit').reset(); $('edit').elements.id.value=''; $('editTitle').textContent='Новая запись'; }
async function load() {
    const current=section, token=++version;
    if (current==='summary') {
        const html=await request('/api/summary');
        if (token===version) $('summary').innerHTML=html;
    } else {
        const p=new URLSearchParams(new FormData($('search')));
        if (!sections[current].related) p.delete('related');
        if (current!=='cars') p.delete('maxMileage');
        const html=await request('/api/'+current+'?'+p);
        if (token===version) $('rows').innerHTML=html;
    }
}
async function openSection(next) {
    section=next; const token=++version; report('');
    document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('active',b.dataset.section===next));
    $('overview').hidden=next!=='summary'; $('workspace').hidden=next==='summary';
    if (next==='summary') { $('summary').innerHTML=''; return load(); }
    const s=sections[next]; $('title').textContent=s.title; $('search').reset(); $('rows').innerHTML='';
    $('searchLabel').firstChild.textContent=s.search+' ';
    $('relatedLabel').hidden=!s.related; $('mileageLabel').hidden=next!=='cars';
    $('relatedLabel').firstChild.textContent=s.related==='drivers'?'Водитель ':'Автомобиль ';
    $('columns').innerHTML=['ID',...s.fields.map(f=>f[1]),...(next==='cars'?['Статус ТО']:[]),'Действия'].map(t=>'<th>'+t+'</th>').join('');
    $('fields').innerHTML='';
    let options='';
    if (s.related) {
        options=await request('/api/'+s.related+'/options');
        if (token!==version) return;
    }
    $('search').elements.related.innerHTML='<option value="">Все</option>'+options;
    for (const [name,label,type,max] of s.fields) {
        const wrapper=document.createElement('label'); wrapper.textContent=label+' ';
        const field=document.createElement(type==='drivers'||type==='cars'?'select':'input');
        field.name=name; field.required=name!=='driver';
        if (field.tagName==='SELECT') field.innerHTML='<option value="">'+(name==='driver'?'Не назначен':'Выберите автомобиль')+'</option>'+options;
        else {field.type=type==='decimal'?'number':type; if(max) field.maxLength=max; if(type==='decimal'){field.step='0.01';field.min='0.01';} if(type==='number')field.min='0';}
        wrapper.append(field); $('fields').append(wrapper);
    }
    resetEdit(); await load();
}
async function post(action, data) {
    const current=section;
    const text=await request('/api/'+current+'/'+action,{method:'POST',body:new URLSearchParams(data)});
    if(current===section){resetEdit(); await load(); report(text);}
}
function run(promise) { promise.catch(e=>report(e.message,true)); }
document.querySelector('nav').onclick=e=>{if(e.target.dataset.section)run(openSection(e.target.dataset.section));};
$('search').onsubmit=e=>{e.preventDefault();report('');run(load());};
$('clearFilters').onclick=()=>{$('search').reset();report('');run(load());};
$('edit').onsubmit=e=>{e.preventDefault();report('');run(post('save',new FormData($('edit'))));};
$('resetEdit').onclick=resetEdit;
$('rows').onclick=e=>{
    const row=e.target.closest('tr'); if(!row||section==='summary')return;
    const id=row.cells[0].textContent;
    if(e.target.hasAttribute('data-edit')){
        $('edit').elements.id.value=id;
        sections[section].fields.forEach((f,i)=>$('edit').elements[f[0]].value=row.cells[i+1].dataset.value);
        $('editTitle').textContent='Редактирование записи № '+id; $('editTitle').scrollIntoView({block:'nearest'});
    }else if(e.target.hasAttribute('data-delete')&&confirm('Удалить запись № '+id+'?'))run(post('delete',{id}));
};
run(openSection('summary'));
