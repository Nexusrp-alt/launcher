package com.glory.launcher.network;

import java.util.ArrayList;

import retrofit2.Call;
import retrofit2.http.GET;

public interface Api {

    @GET("/nexus/api.json")
    Call<Links> getLinks();

    @GET("/nexus/servers.json")
    Call<ArrayList<Server>> getServers();

    @GET("/nexus/news.json")
    Call<ArrayList<Story>> getStories();
}

