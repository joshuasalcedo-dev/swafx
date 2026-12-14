package io.joshuasalcedo.swafx.ui.application.search.service;


public interface Query<DATA, PARAMS>{
        DATA query(PARAMS params);
}
