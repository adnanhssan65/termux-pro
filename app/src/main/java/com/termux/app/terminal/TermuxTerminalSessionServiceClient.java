package com.termux.app.terminal;

import android.app.Service;

import androidx.annotation.NonNull;

import com.termux.app.BulkRunHelper;
import com.termux.app.TermuxService;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;

/** The {@link TerminalSessionClient} implementation that may require a {@link Service} for its interface methods. */
public class TermuxTerminalSessionServiceClient extends TermuxTerminalSessionClientBase {

    private static final String LOG_TAG = "TermuxTerminalSessionServiceClient";

    private final TermuxService mService;

    public TermuxTerminalSessionServiceClient(TermuxService service) {
        this.mService = service;
    }

    /**
     * Termux Mod v153: base class ki onSessionFinished khaali
     * hai — activity band na ho to khatam hone wali khabar
     * kahin nahi jati. App-launched run (BulkRun- nishan) agar
     * TermuxActivity ke bind hone se PEHLE hi safai se
     * (exit 0) khatam ho jaye, to v152 wala auto-return
     * activity client tak kabhi nahi pohanchta (us waqt
     * session ka client YEHI hota hai) or terminal khula reh
     * jata. Aisi surat me khatam hone ka record service me
     * rakh do — bind hote hi activity client wahi auto-return
     * kar dega. Hath ke sessions is me kabhi nahi ate.
     */
    @Override
    public void onSessionFinished(@NonNull TerminalSession finishedSession) {
        if (BulkRunHelper.isRunSessionName(finishedSession.mSessionName)
            && finishedSession.getExitStatus() == 0) {
            mService.noteBulkRunSessionFinishedBeforeBind(finishedSession);
            // v153 wala rasta hi rehne do: bind hote hi
            // activity client is session ko hata kar
            // auto-return kar dega — yahan finish() bulane
            // se wo record bekaar ho jata.
            return;
        }
        // Termux Mod v158 (owner ki report: notification me
        // "Termux — 4 sessions" — har run ek session peeche
        // chhor jata tha): is override ne upstream wala
        // finish() wala qadam kahin kho diya tha. Session ka
        // process khatam hone par jab tak termuxSession
        // .finish() na bula jaye, TermuxService ka
        // onTermuxSessionExited kabhi nahi chalta or session
        // list (or notification ki ginti) se kabhi nahi
        // hatta. Popup-view runs ka client hamesha YEHI
        // hota hai (activity bind hi nahi hoti), is liye har
        // khatam shuda run ek zombie session ban jata tha.
        // Ab: khatam shuda session ka lifecycle yahin poora
        // karo — bilkul wese hi jese activity client apne
        // raste par karta hai. Chalti hui (abhi na mari)
        // session par finish() khud hi ruk jata hai
        // (isRunning check), is liye ye har khatam shuda
        // session ke liye mehfooz hai.
        TermuxSession termuxSession = mService.getTermuxSessionForTerminalSession(finishedSession);
        if (termuxSession != null)
            termuxSession.finish();
    }

    @Override
    public void setTerminalShellPid(@NonNull TerminalSession terminalSession, int pid) {
        TermuxSession termuxSession = mService.getTermuxSessionForTerminalSession(terminalSession);
        if (termuxSession != null)
            termuxSession.getExecutionCommand().mPid = pid;
    }

}
