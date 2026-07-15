package nisargpatel.deadreckoning.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OsmGraph {

    private Map<String, OsmNode> nodes = new LinkedHashMap<>();
    private List<OsmEdge> edges = new ArrayList<>();

    public Map<String, OsmNode> getNodes() {
        return nodes;
    }

    public List<OsmEdge> getEdges() {
        return edges;
    }
}
