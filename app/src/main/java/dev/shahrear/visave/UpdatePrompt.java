package dev.shahrear.visave;

import android.content.Intent;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

/** UI for the existing Dashboard and Settings. Only a button click can start a download. */
final class UpdatePrompt {
    private final MainScreenActivity a;
    private final Updates vm;
    private final ActivityResultLauncher<Intent> settings;
    private AlertDialog dialog;
    private ProgressBar bar;
    private TextView counter;
    private boolean started;
    private final ActivityResultLauncher<Intent> installer;
    private Updates.Phase shown;

    UpdatePrompt(MainScreenActivity activity){
        a=activity;
        vm=new ViewModelProvider(a).get(Updates.class);
        installer=a.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
            // A successful replacement restarts the process. If the user returns
            // to the same running build, a critical release still needs a decision.
            if(vm.release!=null && vm.release.critical)vm.check(false);
        });
        settings=a.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
            vm.inSettings=false;
            if(vm.phase.getValue()!=Updates.Phase.OFFER)return;
            if(UpdateInstaller.permitted(a))vm.download();
            else vm.failed(R.string.update_permission_denied);
        });
        View check=a.findViewById(R.id.check_updates);
        if(check!=null)check.setOnClickListener(v->vm.check(true));
        vm.phase.observe(a,phase->render());
        vm.percent.observe(a,this::progress);
    }

    void resume(){
        if(!started){
            started=true;
            if(a instanceof DashboardActivity)vm.check(false);
        }
        // The lifecycle may not be RESUMED until the next main-loop turn.
        a.getWindow().getDecorView().post(this::render);
    }

    void close(){
        if(dialog!=null)dialog.dismiss();
        dialog=null;
        shown=null;
        bar=null;
        counter=null;
    }

    private void progress(int percent){
        if(bar!=null){
            bar.setProgress(percent);
            counter.setText(percent+"%");
        }
    }

    private void leave(){
        vm.dismiss();
        if(vm.release!=null && vm.release.critical)a.finishAffinity();
    }

    private void permission(){
        vm.inSettings=true;
        try{settings.launch(UpdateInstaller.permission(a));}
        catch(RuntimeException e){
            vm.inSettings=false;
            vm.failed(R.string.update_installer_failed);
        }
    }

    private void render(){
        if(!a.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                || a.isFinishing() || vm.inSettings)return;
        Updates.Phase phase=vm.phase.getValue();
        if(phase==shown)return;
        close();
        shown=phase;
        AlertDialog.Builder builder=new AlertDialog.Builder(a);
        switch(phase){
            case IDLE:return;
            case CHECKING:
                if(!vm.manual())return;
                builder.setMessage(R.string.update_checking)
                        .setNegativeButton(R.string.update_cancel,(d,i)->vm.dismiss());
                break;
            case NOTICE:
                Toast.makeText(a,vm.notice,Toast.LENGTH_LONG).show();
                vm.dismiss();
                if(vm.release!=null && vm.release.critical)vm.check(false);
                return;
            case OFFER:
                boolean required=vm.release.critical;
                boolean allowed=UpdateInstaller.permitted(a);
                String body=vm.release.notes;
                if(!allowed)body+="\n\n"+a.getString(R.string.update_permission);
                builder.setTitle(a.getString(required?R.string.update_required:R.string.update_ready,vm.release.version))
                        .setMessage(body).setCancelable(!required)
                        .setPositiveButton(R.string.update_now,(d,i)->{
                            if(UpdateInstaller.permitted(a))vm.download();
                            else permission();
                        })
                        .setNegativeButton(required?R.string.update_exit:R.string.update_later,(d,i)->leave());
                break;
            case DOWNLOAD:
                LinearLayout panel=new LinearLayout(a);
                int pad=a.getResources().getDimensionPixelSize(R.dimen.gutter);
                panel.setPadding(pad,pad,pad,pad);
                panel.setGravity(android.view.Gravity.CENTER_VERTICAL);
                bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                counter=new TextView(a);
                counter.setPadding(pad,0,0,0);
                panel.addView(bar,new LinearLayout.LayoutParams(0,-2,1f));
                panel.addView(counter);
                progress(vm.percent.getValue());
                builder.setTitle(a.getString(R.string.update_loading,vm.release.version)).setView(panel)
                        .setCancelable(!vm.release.critical)
                        .setNegativeButton(vm.release.critical?R.string.update_exit:R.string.update_cancel,(d,i)->leave());
                break;
            case VERIFY:
                builder.setMessage(R.string.update_verifying).setCancelable(false);
                break;
            case INSTALL:
                vm.dismiss();
                try{
                    if(!UpdateInstaller.permitted(a)){vm.failed(R.string.update_permission_denied);return;}
                    installer.launch(UpdateInstaller.view(a,vm.apk));
                }catch(RuntimeException e){vm.failed(R.string.update_installer_failed);}
                return;
        }
        builder.setOnCancelListener(d->vm.dismiss());
        dialog=builder.show();
    }
}
