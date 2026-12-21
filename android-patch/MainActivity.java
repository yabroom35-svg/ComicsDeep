package com.comicreader.app;

import android.content.Intent;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private ComicReaderLayout reader;

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        Models.initFont(this);
        Models.loadPrefs(getSharedPreferences("comic_prefs", MODE_PRIVATE));
        reader = new ComicReaderLayout(this);
        setContentView(reader);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (reader != null) reader.onPickResult(req, res, data);
    }
}
