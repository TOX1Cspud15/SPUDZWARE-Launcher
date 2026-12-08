(function(){
  function fail(message){var root=document.getElementById('boot-fallback');if(!root)return;var title=root.querySelector('h1');if(title)title.textContent='The interface couldn’t load.';var detail=root.querySelector('p');if(detail)detail.textContent='Reload the launcher to try again. Your local files have not been reset.';var button=root.querySelector('button');if(button)button.hidden=false;var details=root.querySelector('pre');if(details)details.textContent=String(message).slice(0,2000);}
  window.addEventListener('error',function(event){if(event.target&&event.target.tagName==='SCRIPT')fail('A required interface script could not be loaded.');else if(event.error)fail(event.message);},true);
  var button=document.querySelector('#boot-fallback button');if(button)button.addEventListener('click',function(){location.reload();});
  var video=document.querySelector('#boot-fallback video');if(video)video.addEventListener('error',function(){video.hidden=true;if(video.previousElementSibling)video.previousElementSibling.hidden=false;},true);
})();
