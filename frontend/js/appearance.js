/* Preferência local ao navegador; padrão do sistema se não houver escolha. */
(function(){
 'use strict';
 const root=document.documentElement,key='erp-familiar-theme';
 const media=window.matchMedia('(prefers-color-scheme: dark)');
 let chosen=null;
 try{const saved=localStorage.getItem(key);if(saved==='light'||saved==='dark')chosen=saved;}catch{}
 function apply(){
  const dark=(chosen|| (media.matches?'dark':'light'))==='dark';
  root.dataset.theme=dark?'dark':'light';
  const meta=document.querySelector('meta[name="theme-color"]');if(meta)meta.content=dark?'#111317':'#f4f5f7';
  for(const b of document.querySelectorAll('[data-theme-toggle]')){
   b.textContent=dark?'☀ Tema claro':'☾ Tema escuro';b.setAttribute('aria-label',dark?'Ativar tema claro':'Ativar tema escuro');b.setAttribute('aria-pressed',String(dark));
  }
 }
 apply();
 if(media.addEventListener)media.addEventListener('change',()=>{if(!chosen)apply();});
 window.addEventListener('storage',e=>{if(e.key===key){chosen=['light','dark'].includes(e.newValue)?e.newValue:null;apply();}});
 document.addEventListener('DOMContentLoaded',()=>{
  apply();
  for(const b of document.querySelectorAll('[data-theme-toggle]'))b.addEventListener('click',()=>{
   chosen=root.dataset.theme==='dark'?'light':'dark';try{localStorage.setItem(key,chosen);}catch{}apply();
  });
  const sidebar=document.querySelector('.sidebar'),toggle=document.getElementById('nav-toggle');
  if(!sidebar||!toggle)return;
  const small=window.matchMedia('(max-width:1024px)');
  function nav(open){sidebar.classList.toggle('nav-open',open);toggle.setAttribute('aria-expanded',String(open));toggle.textContent=open?'✕ Fechar':'☰ Menu';}
  nav(false);
  toggle.addEventListener('click',()=>nav(!sidebar.classList.contains('nav-open')));
  if(small.addEventListener)small.addEventListener('change',()=>nav(false));
  document.addEventListener('keydown',e=>{if(e.key==='Escape'&&small.matches&&sidebar.classList.contains('nav-open')){nav(false);toggle.focus();}});
  for(const b of sidebar.querySelectorAll('.menu-item'))b.addEventListener('click',()=>{
   for(const other of sidebar.querySelectorAll('.menu-item'))other.removeAttribute('aria-current');
   b.setAttribute('aria-current','page');
   if(small.matches){const hadFocus=sidebar.contains(document.activeElement);nav(false);if(hadFocus)toggle.focus({preventScroll:true});window.scrollTo(0,0);}
   else{const main=document.querySelector('.main-content');if(main)main.scrollTop=0;}
  });
 });
})();
