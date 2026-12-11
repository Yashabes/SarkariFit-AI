package com.sarkarifit.discovery.adapter;

import com.sarkarifit.discovery.model.Discovery.Candidate;
import java.net.URI;
import java.util.List;

public interface RecruitmentSourceAdapter {

    enum Resource { ROBOTS, LISTING, PDF }

    String code();
    URI listing();
    default String listingMediaType() { return "text/html"; }
    boolean permits(URI uri, Resource resource);
    List<Candidate> discover(byte[] html, URI listing);
}
