// Independent loading recovery; never clears the owner's notes, lists or recipes.
const retry=document.getElementById('startup-retry');if(retry){retry.addEventListener('click',()=>location.reload());setTimeout(()=>{if(retry.isConnected)retry.hidden=false},8000)}
