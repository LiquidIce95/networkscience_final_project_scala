import os
import time
from collections import deque
from dataclasses import dataclass
from typing import Deque, Dict, FrozenSet, List, Set, Tuple

#python version 3.11.2

class SymmetricPackedAdjacencyLayer:
	"""
	Symmetric packed adjacency for a simple undirected graph on a fixed number of vertices.

	The layer represents an undirected simple graph on vertices {0,1,...,number_of_vertices-1}.
	Only the upper triangle (vertex_index_left < vertex_index_right) is stored.
	Each potential undirected edge (i,j) with i<j is mapped to a unique packed edge index in [0, number_of_possible_edges).

	@param number_of_vertices
		The number of vertices in this layer. Vertices are indexed 0..number_of_vertices-1.

	@return
		An object providing packed storage and methods to set and query edges.
	"""

	def __init__(self, number_of_vertices: int):
		"""
		Construct an empty packed adjacency layer.

		@param number_of_vertices
			The number of vertices in this layer. Vertices are indexed 0..number_of_vertices-1.

		@return
			None. Initializes internal packed bit storage to all zeros.
		"""
		self.number_of_vertices: int = number_of_vertices
		self.number_of_possible_edges: int = number_of_vertices * (number_of_vertices - 1) // 2
		self.number_of_64bit_words: int = (self.number_of_possible_edges + 63) // 64
		self.packed_bit_words: List[int] = [0] * self.number_of_64bit_words

	def packed_row_offset(self, vertex_index_left: int) -> int:
		"""
		Return the starting packed edge index for all edges (vertex_index_left, j) with j>vertex_index_left.

		@param vertex_index_left
			The left endpoint vertex index i.

		@return
			The packed edge index offset corresponding to the first potential edge (i, i+1).
		"""
		return (
			vertex_index_left * (self.number_of_vertices - 1)
			- (vertex_index_left * (vertex_index_left - 1)) // 2
		)

	def packed_edge_index(self, vertex_index_left: int, vertex_index_right: int) -> int:
		"""
		Map an undirected edge (vertex_index_left, vertex_index_right) with vertex_index_left < vertex_index_right
		to its packed edge index.

		@param vertex_index_left
			The smaller vertex index i.

		@param vertex_index_right
			The larger vertex index j.

		@return
			The packed edge index k in [0, number_of_possible_edges).
		"""
		return self.packed_row_offset(vertex_index_left) + (vertex_index_right - vertex_index_left - 1)

	def edge_present_at_index(self, packed_edge_index: int) -> bool:
		"""
		Check whether the bit for a packed edge index is set.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			True iff the corresponding edge bit is set.
		"""
		word_index: int = packed_edge_index >> 6
		bit_position: int = packed_edge_index & 63
		return ((self.packed_bit_words[word_index] >> bit_position) & 1) == 1

	def set_edge_present_at_index(self, packed_edge_index: int) -> None:
		"""
		Set the bit corresponding to a packed edge index.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			None. Mutates the packed bit storage by setting that edge bit to 1.
		"""
		word_index: int = packed_edge_index >> 6
		bit_position: int = packed_edge_index & 63
		self.packed_bit_words[word_index] = self.packed_bit_words[word_index] | (1 << bit_position)

	def clear_all_edges(self) -> None:
		"""
		Clear all edges in this layer.

		@param
			None.

		@return
			None. Mutates the packed bit storage by setting all words to 0.
		"""
		for word_index in range(self.number_of_64bit_words):
			self.packed_bit_words[word_index] = 0


class LayerEdgePresenceCounts:
	"""
	Counts for each possible undirected edge (packed edge index) how many layers contain that edge.

	Storage is chunked to avoid a single huge contiguous allocation.
	Each counter is stored as an unsigned byte (0..255) semantics. So each byte corresponds to 
	the counted edges across layers of one particular node pair. A chunk contains a fixed number of such count
	and a chunk is implemented as an byte array

	@param number_of_possible_edges
		The number of possible undirected edges, i.e. n*(n-1)/2.

	@param chunk_size_in_edges
		The number of edge counters per chunk. Total memory is split across chunks.

	@return
		An object supporting increment, random access get, and zeroing operations.
	"""

	def __init__(self, number_of_possible_edges: int, chunk_size_in_edges: int):
		"""
		Construct chunked byte counters for edge presence.

		@param number_of_possible_edges
			The number of possible undirected edges, i.e. n*(n-1)/2.

		@param chunk_size_in_edges
			The number of edge counters per chunk.

		@return
			None. Initializes all counters to 0.
		"""
		self.number_of_possible_edges: int = number_of_possible_edges
		self.chunk_size_in_edges: int = chunk_size_in_edges

		number_of_chunks: int = (number_of_possible_edges + chunk_size_in_edges - 1) // chunk_size_in_edges
		self.byte_counter_chunks: List[bytearray] = []

		for chunk_index in range(number_of_chunks):
			chunk_start_edge_index: int = chunk_index * chunk_size_in_edges
			chunk_length: int = chunk_size_in_edges
			if chunk_start_edge_index + chunk_length > number_of_possible_edges:
				chunk_length = number_of_possible_edges - chunk_start_edge_index
			self.byte_counter_chunks.append(bytearray(chunk_length))

	def _chunk_index_for_edge(self, packed_edge_index: int) -> int:
		"""
		Map a packed edge index to its chunk index.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			The integer chunk index.
		"""
		return packed_edge_index // self.chunk_size_in_edges

	def _chunk_offset_for_edge(self, packed_edge_index: int) -> int:
		"""
		Map a packed edge index to its within-chunk offset.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			The within-chunk offset position.
		"""
		return packed_edge_index % self.chunk_size_in_edges

	def increment_edge_count(self, packed_edge_index: int) -> None:
		"""
		Increment the presence counter for a given packed edge index by 1 modulo 256.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			None. Mutates the internal byte counter storage.
		"""
		chunk_index: int = self._chunk_index_for_edge(packed_edge_index=packed_edge_index)
		chunk_offset: int = self._chunk_offset_for_edge(packed_edge_index=packed_edge_index)
		current_value: int = self.byte_counter_chunks[chunk_index][chunk_offset]
		self.byte_counter_chunks[chunk_index][chunk_offset] = (current_value + 1) & 255

	def get_edge_count(self, packed_edge_index: int) -> int:
		"""
		Get the presence counter for a given packed edge index.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			The integer count in 0..255.
		"""
		chunk_index: int = self._chunk_index_for_edge(packed_edge_index=packed_edge_index)
		chunk_offset: int = self._chunk_offset_for_edge(packed_edge_index=packed_edge_index)
		return int(self.byte_counter_chunks[chunk_index][chunk_offset])

	def set_edge_count_to_zero(self, packed_edge_index: int) -> None:
		"""
		Set the presence counter for a given packed edge index to 0.

		@param packed_edge_index
			The packed edge index k in [0, number_of_possible_edges).

		@return
			None. Mutates the internal byte counter storage.
		"""
		chunk_index: int = self._chunk_index_for_edge(packed_edge_index=packed_edge_index)
		chunk_offset: int = self._chunk_offset_for_edge(packed_edge_index=packed_edge_index)
		self.byte_counter_chunks[chunk_index][chunk_offset] = 0

	def set_edge_count_range_to_zero(self, packed_edge_index_start_inclusive: int, packed_edge_index_end_exclusive: int) -> None:
		"""
		Set the presence counters for a half-open packed edge index interval [start, end) to 0.

		@param packed_edge_index_start_inclusive
			The inclusive start packed edge index.

		@param packed_edge_index_end_exclusive
			The exclusive end packed edge index.

		@return
			None. Mutates the internal byte counter storage.
		"""
		if packed_edge_index_end_exclusive <= packed_edge_index_start_inclusive:
			return

		start_index: int = packed_edge_index_start_inclusive
		end_index: int = packed_edge_index_end_exclusive

		if start_index < 0:
			start_index = 0
		if end_index > self.number_of_possible_edges:
			end_index = self.number_of_possible_edges

		start_chunk_index: int = self._chunk_index_for_edge(packed_edge_index=start_index)
		end_chunk_index: int = self._chunk_index_for_edge(packed_edge_index=end_index - 1)

		if start_chunk_index == end_chunk_index:
			start_offset: int = self._chunk_offset_for_edge(packed_edge_index=start_index)
			end_offset: int = self._chunk_offset_for_edge(packed_edge_index=end_index - 1) + 1
			self.byte_counter_chunks[start_chunk_index][start_offset:end_offset] = b"\x00" * (end_offset - start_offset)
			return

		start_offset = self._chunk_offset_for_edge(packed_edge_index=start_index)
		self.byte_counter_chunks[start_chunk_index][start_offset:] = b"\x00" * (len(self.byte_counter_chunks[start_chunk_index]) - start_offset)

		for chunk_index in range(start_chunk_index + 1, end_chunk_index):
			self.byte_counter_chunks[chunk_index][:] = b"\x00" * len(self.byte_counter_chunks[chunk_index])

		end_offset = self._chunk_offset_for_edge(packed_edge_index=end_index - 1) + 1
		self.byte_counter_chunks[end_chunk_index][:end_offset] = b"\x00" * end_offset


class DisjointSetUnionWithPathCompression:
	"""
	Disjoint Set Union (Union-Find) data structure with path compression and union by rank.

	@param number_of_vertices
		The number of elements managed by the structure (0..number_of_vertices-1).

	@return
		An object supporting find and union operations.
	"""

	def __init__(self, number_of_vertices: int):
		"""
		Construct a DSU over vertices 0..number_of_vertices-1.

		@param number_of_vertices
			The number of elements.

		@return
			None. Initializes each element to be its own parent.
		"""
		self.parent_vertex_index: List[int] = list(range(number_of_vertices))
		self.rank_value: List[int] = [0] * number_of_vertices

	def find_representative(self, vertex_index: int) -> int:
		"""
		Find the representative element of the set containing vertex_index.

		@param vertex_index
			The vertex whose set representative is requested.

		@return
			The representative vertex index after path compression.
		"""
		representative: int = vertex_index
		while self.parent_vertex_index[representative] != representative:
			representative = self.parent_vertex_index[representative]

		current: int = vertex_index

		## here we do the path compresion for faster lookup next time
		while self.parent_vertex_index[current] != current:
			parent: int = self.parent_vertex_index[current]
			self.parent_vertex_index[current] = representative
			current = parent

		return representative

	def union_sets(self, vertex_index_left: int, vertex_index_right: int) -> None:
		"""
		Union the sets containing vertex_index_left and vertex_index_right.

		@param vertex_index_left
			A vertex index in the first set.

		@param vertex_index_right
			A vertex index in the second set.

		@return
			None. Mutates the DSU internal parent/rank arrays.
		"""
		representative_left: int = self.find_representative(vertex_index=vertex_index_left)
		representative_right: int = self.find_representative(vertex_index=vertex_index_right)

		if representative_left == representative_right:
			return

		if self.rank_value[representative_left] < self.rank_value[representative_right]:
			self.parent_vertex_index[representative_left] = representative_right
			return

		if self.rank_value[representative_left] > self.rank_value[representative_right]:
			self.parent_vertex_index[representative_right] = representative_left
			return

		self.parent_vertex_index[representative_right] = representative_left
		self.rank_value[representative_left] += 1


@dataclass
class CompressedSparseRowGraph:
	"""
	Compressed Sparse Row representation of an undirected graph.

	offsets[vertex]..offsets[vertex+1]-1 are indices in neighbors array for the adjacency list of vertex.

	@param offsets
		Array of length (number_of_vertices + 1) where offsets[v] is the start position.

	@param neighbors
		Concatenated neighbor lists.

	@return
		A CSR graph container.
	"""
	offsets: List[int]
	neighbors: List[int]


class GraphComponentExtractionAlgorithms:
	"""
	Collection of static graph routines:
	- Build thresholded edge list from counts
	- T-core pruning
	- Triangle-support pruning
	- Connected components over remaining vertices
	"""

	@staticmethod
	def build_compressed_sparse_row_graph(
		number_of_vertices: int,
		edge_endpoint_left_list: List[int],
		edge_endpoint_right_list: List[int],
		vertex_degrees: List[int]
	) -> CompressedSparseRowGraph:
		"""
		Build CSR from an undirected edge list, given degrees.

		@param number_of_vertices
			The number of vertices in the graph.

		@param edge_endpoint_left_list
			List of left endpoints for edges (same length as edge_endpoint_right_list).

		@param edge_endpoint_right_list
			List of right endpoints for edges.

		@param vertex_degrees
			List of degrees per vertex implied by the edge list.

		@return
			A CompressedSparseRowGraph instance representing the same undirected graph.
		"""
		offsets: List[int] = [0] * (number_of_vertices + 1)
		for vertex_index in range(number_of_vertices):
			offsets[vertex_index + 1] = offsets[vertex_index] + vertex_degrees[vertex_index]

		neighbors: List[int] = [0] * offsets[number_of_vertices]
		write_positions: List[int] = offsets[:-1].copy()

		for edge_index in range(len(edge_endpoint_left_list)):
			vertex_left: int = edge_endpoint_left_list[edge_index]
			vertex_right: int = edge_endpoint_right_list[edge_index]

			position_left: int = write_positions[vertex_left]
			neighbors[position_left] = vertex_right
			write_positions[vertex_left] = position_left + 1

			position_right: int = write_positions[vertex_right]
			neighbors[position_right] = vertex_left
			write_positions[vertex_right] = position_right + 1

		return CompressedSparseRowGraph(offsets=offsets, neighbors=neighbors)

	@staticmethod
	def sort_all_csr_neighbor_lists_in_place(number_of_vertices: int, compressed_sparse_row_graph: CompressedSparseRowGraph) -> None:
		"""
		Sort each vertex's CSR neighbor list in nondecreasing order.

		@param number_of_vertices
			The number of vertices.

		@param compressed_sparse_row_graph
			The CSR graph whose neighbor lists are to be sorted in place.

		@return
			None. Mutates compressed_sparse_row_graph.neighbors in place.
		"""
		for vertex_index in range(number_of_vertices):
			start_index: int = compressed_sparse_row_graph.offsets[vertex_index]
			end_index: int = compressed_sparse_row_graph.offsets[vertex_index + 1]
			if end_index - start_index > 1:
				compressed_sparse_row_graph.neighbors[start_index:end_index] = sorted(
					compressed_sparse_row_graph.neighbors[start_index:end_index]
				)

	@staticmethod
	def build_edge_list_after_layer_threshold(
		number_of_vertices: int,
		layer_edge_presence_counts: LayerEdgePresenceCounts,
		minimum_layer_count_threshold: int
	) -> Tuple[List[int], List[int], List[int]]:
		"""
		Construct an undirected edge list (i,j) for which the aggregated layer count >= threshold.

		@param number_of_vertices
			The number of vertices in the multiplex.

		@param layer_edge_presence_counts
			Counts per packed edge index of how many layers contain that edge.

		@param minimum_layer_count_threshold
			Keep an edge iff its layer count is >= this value.

		@return
			(edge_endpoint_left_list, edge_endpoint_right_list, vertex_degrees)
			where vertex_degrees[v] is the degree of vertex v in the returned edge list.
		"""
		edge_endpoint_left_list: List[int] = []
		edge_endpoint_right_list: List[int] = []
		vertex_degrees: List[int] = [0] * number_of_vertices

		packed_edge_index: int = 0
		for vertex_index_left in range(number_of_vertices):
			for vertex_index_right in range(vertex_index_left + 1, number_of_vertices):
				if layer_edge_presence_counts.get_edge_count(packed_edge_index=packed_edge_index) >= minimum_layer_count_threshold:
					edge_endpoint_left_list.append(vertex_index_left)
					edge_endpoint_right_list.append(vertex_index_right)
					vertex_degrees[vertex_index_left] += 1
					vertex_degrees[vertex_index_right] += 1
				packed_edge_index += 1

		return edge_endpoint_left_list, edge_endpoint_right_list, vertex_degrees

	@staticmethod
	def compute_t_core_vertex_survival_mask(
		number_of_vertices: int,
		compressed_sparse_row_graph: CompressedSparseRowGraph,
		initial_vertex_degrees: List[int],
		minimum_core_degree_threshold: int
	) -> List[bool]:
		"""
		Compute which vertices survive t-core peeling (degree >= t in the induced subgraph).

		@param number_of_vertices
			The number of vertices.

		@param compressed_sparse_row_graph
			CSR graph defining adjacency.

		@param initial_vertex_degrees
			Degree list for the CSR graph.

		@param minimum_core_degree_threshold
			The t-core parameter t. Vertices with degree < t are iteratively removed.

		@return
			A boolean list alive_mask where alive_mask[v] is True iff v survives the t-core peeling.
		"""
		alive_mask: List[bool] = [True] * number_of_vertices
		current_degrees: List[int] = initial_vertex_degrees.copy()

		queue: Deque[int] = deque()
		for vertex_index in range(number_of_vertices):
			if current_degrees[vertex_index] < minimum_core_degree_threshold:
				queue.append(vertex_index)

		while queue:
			removed_vertex: int = queue.popleft()
			if not alive_mask[removed_vertex]:
				continue
			if current_degrees[removed_vertex] >= minimum_core_degree_threshold:
				continue

			alive_mask[removed_vertex] = False
			start_index: int = compressed_sparse_row_graph.offsets[removed_vertex]
			end_index: int = compressed_sparse_row_graph.offsets[removed_vertex + 1]
			for neighbor_position in range(start_index, end_index):
				neighbor_vertex: int = compressed_sparse_row_graph.neighbors[neighbor_position]
				if alive_mask[neighbor_vertex]:
					current_degrees[neighbor_vertex] -= 1
					if current_degrees[neighbor_vertex] < minimum_core_degree_threshold:
						queue.append(neighbor_vertex)

		return alive_mask

	@staticmethod
	def filter_edge_list_by_vertex_survival_mask(
		number_of_vertices: int,
		edge_endpoint_left_list: List[int],
		edge_endpoint_right_list: List[int],
		alive_mask: List[bool]
	) -> Tuple[List[int], List[int], List[int]]:
		"""
		Filter an edge list to keep only edges whose endpoints are both alive.

		@param number_of_vertices
			The number of vertices.

		@param edge_endpoint_left_list
			List of left endpoints.

		@param edge_endpoint_right_list
			List of right endpoints.

		@param alive_mask
			Boolean list indicating which vertices are alive.

		@return
			(filtered_left_endpoints, filtered_right_endpoints, filtered_degrees)
		"""
		filtered_left_endpoints: List[int] = []
		filtered_right_endpoints: List[int] = []
		filtered_degrees: List[int] = [0] * number_of_vertices

		for edge_index in range(len(edge_endpoint_left_list)):
			vertex_left: int = edge_endpoint_left_list[edge_index]
			vertex_right: int = edge_endpoint_right_list[edge_index]
			if alive_mask[vertex_left] and alive_mask[vertex_right]:
				filtered_left_endpoints.append(vertex_left)
				filtered_right_endpoints.append(vertex_right)
				filtered_degrees[vertex_left] += 1
				filtered_degrees[vertex_right] += 1

		return filtered_left_endpoints, filtered_right_endpoints, filtered_degrees

	@staticmethod
	def count_sorted_neighbor_list_intersection_size(
		sorted_neighbors: List[int],
		left_start_index: int,
		left_end_index: int,
		right_start_index: int,
		right_end_index: int
	) -> int:
		"""
		Count the size of the intersection of two sorted neighbor subarrays.

		@param sorted_neighbors
			The CSR neighbors array.

		@param left_start_index
			Start offset for the first vertex's neighbor list.

		@param left_end_index
			End offset (exclusive) for the first vertex's neighbor list.

		@param right_start_index
			Start offset for the second vertex's neighbor list.

		@param right_end_index
			End offset (exclusive) for the second vertex's neighbor list.

		@return
			The number of common neighbors.
		"""
		left_pointer: int = left_start_index
		right_pointer: int = right_start_index
		intersection_count: int = 0

		while left_pointer < left_end_index and right_pointer < right_end_index:
			left_neighbor: int = sorted_neighbors[left_pointer]
			right_neighbor: int = sorted_neighbors[right_pointer]

			if left_neighbor == right_neighbor:
				intersection_count += 1
				left_pointer += 1
				right_pointer += 1
				continue

			if left_neighbor < right_neighbor:
				left_pointer += 1
				continue

			right_pointer += 1

		return intersection_count

	@staticmethod
	def filter_edges_by_triangle_support_threshold(
		number_of_vertices: int,
		edge_endpoint_left_list: List[int],
		edge_endpoint_right_list: List[int],
		compressed_sparse_row_graph_with_sorted_neighbors: CompressedSparseRowGraph,
		minimum_common_neighbor_count_threshold: int
	) -> Tuple[List[int], List[int], List[int]]:
		"""
		Filter an edge list by requiring that endpoints share at least s common neighbors.

		@param number_of_vertices
			The number of vertices.

		@param edge_endpoint_left_list
			List of left endpoints.

		@param edge_endpoint_right_list
			List of right endpoints.

		@param compressed_sparse_row_graph_with_sorted_neighbors
			CSR built from the pre-filtered graph, with each neighbor list sorted.

		@param minimum_common_neighbor_count_threshold
			The triangle support threshold s. Keep edge (a,b) iff |N(a) ∩ N(b)| >= s.

		@return
			(filtered_left_endpoints, filtered_right_endpoints, filtered_degrees)
		"""
		filtered_left_endpoints: List[int] = []
		filtered_right_endpoints: List[int] = []
		filtered_degrees: List[int] = [0] * number_of_vertices

		for edge_index in range(len(edge_endpoint_left_list)):
			vertex_left: int = edge_endpoint_left_list[edge_index]
			vertex_right: int = edge_endpoint_right_list[edge_index]

			left_start_index: int = compressed_sparse_row_graph_with_sorted_neighbors.offsets[vertex_left]
			left_end_index: int = compressed_sparse_row_graph_with_sorted_neighbors.offsets[vertex_left + 1]
			right_start_index: int = compressed_sparse_row_graph_with_sorted_neighbors.offsets[vertex_right]
			right_end_index: int = compressed_sparse_row_graph_with_sorted_neighbors.offsets[vertex_right + 1]

			common_neighbor_count: int = GraphComponentExtractionAlgorithms.count_sorted_neighbor_list_intersection_size(
				sorted_neighbors=compressed_sparse_row_graph_with_sorted_neighbors.neighbors,
				left_start_index=left_start_index,
				left_end_index=left_end_index,
				right_start_index=right_start_index,
				right_end_index=right_end_index
			)

			if common_neighbor_count >= minimum_common_neighbor_count_threshold:
				filtered_left_endpoints.append(vertex_left)
				filtered_right_endpoints.append(vertex_right)
				filtered_degrees[vertex_left] += 1
				filtered_degrees[vertex_right] += 1

		return filtered_left_endpoints, filtered_right_endpoints, filtered_degrees

	@staticmethod
	def connected_components_after_threshold_and_pruning(
		number_of_vertices: int,
		layer_edge_presence_counts: LayerEdgePresenceCounts,
		minimum_layer_count_threshold: int,
		minimum_core_degree_threshold: int,
		minimum_triangle_support_threshold: int
	) -> List[Set[int]]:
		"""
		Run the base extraction pipeline:
		1) Keep edges with layer count >= k
		2) Compute t-core alive mask on that graph, filter edges
		3) Sort neighbor lists, filter edges by triangle support >= s
		4) Compute t-core alive mask again, then return connected components on alive vertices

		@param number_of_vertices
			The number of vertices in the multiplex.

		@param layer_edge_presence_counts
			Counts per packed edge index of how many layers contain that edge.

		@param minimum_layer_count_threshold
			Edge-count threshold k used to build the initial aggregated graph.

		@param minimum_core_degree_threshold
			T-core parameter t used for pruning.

		@param minimum_triangle_support_threshold
			Triangle support parameter s used for pruning edges by common neighbors.

		@return
			A list of connected components, each represented as a set of vertex indices.
		"""
		(edge_endpoint_left_list_0, edge_endpoint_right_list_0, vertex_degrees_0) = (
			GraphComponentExtractionAlgorithms.build_edge_list_after_layer_threshold(
				number_of_vertices=number_of_vertices,
				layer_edge_presence_counts=layer_edge_presence_counts,
				minimum_layer_count_threshold=minimum_layer_count_threshold
			)
		)

		csr_graph_0: CompressedSparseRowGraph = GraphComponentExtractionAlgorithms.build_compressed_sparse_row_graph(
			number_of_vertices=number_of_vertices,
			edge_endpoint_left_list=edge_endpoint_left_list_0,
			edge_endpoint_right_list=edge_endpoint_right_list_0,
			vertex_degrees=vertex_degrees_0
		)

		alive_mask_0: List[bool] = GraphComponentExtractionAlgorithms.compute_t_core_vertex_survival_mask(
			number_of_vertices=number_of_vertices,
			compressed_sparse_row_graph=csr_graph_0,
			initial_vertex_degrees=vertex_degrees_0,
			minimum_core_degree_threshold=minimum_core_degree_threshold
		)

		(edge_endpoint_left_list_1, edge_endpoint_right_list_1, vertex_degrees_1) = (
			GraphComponentExtractionAlgorithms.filter_edge_list_by_vertex_survival_mask(
				number_of_vertices=number_of_vertices,
				edge_endpoint_left_list=edge_endpoint_left_list_0,
				edge_endpoint_right_list=edge_endpoint_right_list_0,
				alive_mask=alive_mask_0
			)
		)

		csr_graph_1: CompressedSparseRowGraph = GraphComponentExtractionAlgorithms.build_compressed_sparse_row_graph(
			number_of_vertices=number_of_vertices,
			edge_endpoint_left_list=edge_endpoint_left_list_1,
			edge_endpoint_right_list=edge_endpoint_right_list_1,
			vertex_degrees=vertex_degrees_1
		)

		GraphComponentExtractionAlgorithms.sort_all_csr_neighbor_lists_in_place(
			number_of_vertices=number_of_vertices,
			compressed_sparse_row_graph=csr_graph_1
		)

		if minimum_triangle_support_threshold == 0:
			(edge_endpoint_left_list_2, edge_endpoint_right_list_2, vertex_degrees_2) = (
				edge_endpoint_left_list_1,
				edge_endpoint_right_list_1,
				vertex_degrees_1
			)
		else:
			(edge_endpoint_left_list_2, edge_endpoint_right_list_2, vertex_degrees_2) = (
				GraphComponentExtractionAlgorithms.filter_edges_by_triangle_support_threshold(
					number_of_vertices=number_of_vertices,
					edge_endpoint_left_list=edge_endpoint_left_list_1,
					edge_endpoint_right_list=edge_endpoint_right_list_1,
					compressed_sparse_row_graph_with_sorted_neighbors=csr_graph_1,
					minimum_common_neighbor_count_threshold=minimum_triangle_support_threshold
				)
			)

		csr_graph_2: CompressedSparseRowGraph = GraphComponentExtractionAlgorithms.build_compressed_sparse_row_graph(
			number_of_vertices=number_of_vertices,
			edge_endpoint_left_list=edge_endpoint_left_list_2,
			edge_endpoint_right_list=edge_endpoint_right_list_2,
			vertex_degrees=vertex_degrees_2
		)

		alive_mask_2: List[bool] = GraphComponentExtractionAlgorithms.compute_t_core_vertex_survival_mask(
			number_of_vertices=number_of_vertices,
			compressed_sparse_row_graph=csr_graph_2,
			initial_vertex_degrees=vertex_degrees_2,
			minimum_core_degree_threshold=minimum_core_degree_threshold
		)

		disjoint_set_union: DisjointSetUnionWithPathCompression = DisjointSetUnionWithPathCompression(
			number_of_vertices=number_of_vertices
		)

		for edge_index in range(len(edge_endpoint_left_list_2)):
			vertex_left: int = edge_endpoint_left_list_2[edge_index]
			vertex_right: int = edge_endpoint_right_list_2[edge_index]
			if alive_mask_2[vertex_left] and alive_mask_2[vertex_right]:
				disjoint_set_union.union_sets(vertex_index_left=vertex_left, vertex_index_right=vertex_right)

		component_map: Dict[int, Set[int]] = {}
		for vertex_index in range(number_of_vertices):
			if alive_mask_2[vertex_index]:
				representative: int = disjoint_set_union.find_representative(vertex_index=vertex_index)
				if representative not in component_map:
					component_map[representative] = set()
				component_map[representative].add(vertex_index)

		components: List[Set[int]] = []
		for component in component_map.values():
			if len(component) > 0:
				components.append(component)

		return components


class MultiplexNetworkFolderLoader:
	"""
	Load multiplex networks from a base directory containing multiple multiplex folders.

	Each multiplex folder contains:
	- 10 layer edge lists as CSV files with header: node_i,node_j
	- true_cliques.csv with header: clique_id,node

	Folder name format (colon-separated):
	seed:number_of_vertices:proba_true_pos:proba_false_pos:multiplex

	@param base_directory_path
		Path to the directory containing multiplex folders.

	@return
		An object that can enumerate multiplex folders and load layers and true cliques.
	"""

	def __init__(self, base_directory_path: str):
		"""
		Construct a loader rooted at base_directory_path.

		@param base_directory_path
			The path containing multiplex subfolders.

		@return
			None.
		"""
		self.base_directory_path: str = base_directory_path

	def _parse_multiplex_folder_name(self, multiplex_folder_name: str) -> Tuple[int, int, float, float]:
		"""
		Parse seed, number_of_vertices, p_true, p_false from a folder name.

		@param multiplex_folder_name
			Folder name in the format seed:number_of_vertices:p_true:p_false:multiplex.

		@return
			(seed, number_of_vertices, probability_true_positive, probability_false_positive)
		"""
		parts: List[str] = multiplex_folder_name.split(":")
		seed_value: int = int(parts[0])
		number_of_vertices: int = int(parts[1])
		probability_true_positive: float = float(parts[2])
		probability_false_positive: float = float(parts[3])
		return seed_value, number_of_vertices, probability_true_positive, probability_false_positive

	def load_packed_layers_from_folder(
		self,
		multiplex_folder_path: str,
		number_of_vertices: int,
		number_of_layers: int
	) -> List[SymmetricPackedAdjacencyLayer]:
		"""
		Load all layers from a multiplex folder into packed adjacency layers.

		@param multiplex_folder_path
			Path to the multiplex folder containing per-layer CSV edge lists.

		@param number_of_vertices
			Number of vertices in the multiplex.

		@param number_of_layers
			Number of layer files expected (typically 10).

		@return
			A list of SymmetricPackedAdjacencyLayer objects, indexed by layer id.
		"""
		packed_layers: List[SymmetricPackedAdjacencyLayer] = []
		for _ in range(number_of_layers):
			packed_layers.append(SymmetricPackedAdjacencyLayer(number_of_vertices=number_of_vertices))

		layer_files: List[str] = []
		for filename in os.listdir(multiplex_folder_path):
			if filename == "true_cliques.csv":
				continue
			file_path: str = os.path.join(multiplex_folder_path, filename)
			if os.path.isfile(file_path):
				layer_files.append(filename)

		def layer_index_from_filename(filename: str) -> int:
			"""
			Extract layer index from filename format seed:number_of_vertices:p_true:p_false:layer_number.

			@param filename
				The filename within the multiplex folder.

			@return
				The integer layer index.
			"""
			parts: List[str] = filename.split(":")
			return int(parts[4])

		layer_files.sort(key=layer_index_from_filename)

		if len(layer_files) != number_of_layers:
			raise ValueError("expected exactly 10 layer files in each multiplex folder")

		for filename in layer_files:
			layer_index: int = layer_index_from_filename(filename=filename)
			layer_object: SymmetricPackedAdjacencyLayer = packed_layers[layer_index]
			file_path = os.path.join(multiplex_folder_path, filename)

			with open(file_path, "r", encoding="utf-8") as file_handle:
				_ = file_handle.readline()
				for line in file_handle:
					stripped_line: str = line.strip()
					if stripped_line == "":
						continue
					left_str, right_str = stripped_line.split(",", 1)
					vertex_left: int = int(left_str)
					vertex_right: int = int(right_str)
					if vertex_left > vertex_right:
						vertex_left, vertex_right = vertex_right, vertex_left
					packed_edge_index: int = layer_object.packed_edge_index(
						vertex_index_left=vertex_left,
						vertex_index_right=vertex_right
					)
					layer_object.set_edge_present_at_index(packed_edge_index=packed_edge_index)

		return packed_layers

	def load_true_clique_vertex_lists_from_folder(self, multiplex_folder_path: str) -> List[List[int]]:
		"""
		Load the ground-truth clique membership from true_cliques.csv.

		@param multiplex_folder_path
			Path to the multiplex folder containing true_cliques.csv.

		@return
			A list of cliques, where each clique is a list of vertex indices. Clique ids are sorted ascending.
		"""
		true_cliques_csv_path: str = os.path.join(multiplex_folder_path, "true_cliques.csv")
		clique_id_to_vertices: Dict[int, List[int]] = {}

		with open(true_cliques_csv_path, "r", encoding="utf-8") as file_handle:
			_ = file_handle.readline()
			for line in file_handle:
				stripped_line: str = line.strip()
				if stripped_line == "":
					continue
				clique_id_str, vertex_str = stripped_line.split(",", 1)
				clique_id: int = int(clique_id_str)
				vertex_index: int = int(vertex_str)
				if clique_id not in clique_id_to_vertices:
					clique_id_to_vertices[clique_id] = []
				clique_id_to_vertices[clique_id].append(vertex_index)

		cliques_sorted_by_id: List[List[int]] = []
		for clique_id in sorted(clique_id_to_vertices.keys()):
			cliques_sorted_by_id.append(clique_id_to_vertices[clique_id])

		return cliques_sorted_by_id

	def list_all_multiplex_folders(self) -> List[Tuple[str, str, int, int, float, float]]:
		"""
		Enumerate multiplex folders inside the base directory.

		@param
			None.

		@return
			A list of tuples:
			(multiplex_folder_name, multiplex_folder_path, seed, number_of_vertices, p_true, p_false)
			sorted by (seed, number_of_vertices, p_true, p_false).
		"""
		folders: List[Tuple[str, str, int, int, float, float]] = []

		for folder_name in os.listdir(self.base_directory_path):
			folder_path: str = os.path.join(self.base_directory_path, folder_name)
			if not os.path.isdir(folder_path):
				continue
			if not folder_name.endswith(":multiplex"):
				continue

			(seed_value, number_of_vertices, probability_true_positive, probability_false_positive) = (
				self._parse_multiplex_folder_name(multiplex_folder_name=folder_name)
			)
			folders.append(
				(folder_name, folder_path, seed_value, number_of_vertices, probability_true_positive, probability_false_positive)
			)

		folders.sort(key=lambda row: (row[2], row[3], row[4], row[5]))
		return folders


def flatten_packed_layers_into_edge_presence_counts(
	packed_layers: List[SymmetricPackedAdjacencyLayer],
	chunk_size_in_edges: int
) -> LayerEdgePresenceCounts:
	"""
	Flatten multiple packed layers into per-edge layer counts.

	For each packed edge index k, the resulting count is the number of layers whose packed bit at k is 1.

	We do this by iterating word by word. within a word we use word_value & -word_value to efficiently skip
	trailing zeroes in the bit representation. This way we dont need to iterate over all possible edges but only 
	over the actual edges present in the layer.

	@param packed_layers
		List of SymmetricPackedAdjacencyLayer objects of equal size.

	@param chunk_size_in_edges
		Chunk size for LayerEdgePresenceCounts internal storage.

	@return
		A LayerEdgePresenceCounts object with counts for all packed edges.
	"""
	number_of_possible_edges: int = packed_layers[0].number_of_possible_edges
	layer_edge_presence_counts: LayerEdgePresenceCounts = LayerEdgePresenceCounts(
		number_of_possible_edges=number_of_possible_edges,
		chunk_size_in_edges=chunk_size_in_edges
	)

	for layer_index in range(len(packed_layers)):
		word_list: List[int] = packed_layers[layer_index].packed_bit_words
		for word_index, packed_word in enumerate(word_list):
			base_packed_edge_index: int = word_index * 64
			word_value: int = packed_word

			while word_value != 0:
				least_significant_set_bit: int = word_value & -word_value
				bit_position: int = (least_significant_set_bit.bit_length() - 1)
				packed_edge_index: int = base_packed_edge_index + bit_position

				if packed_edge_index < number_of_possible_edges:
					layer_edge_presence_counts.increment_edge_count(packed_edge_index=packed_edge_index)

				word_value = word_value & (word_value - 1)

	return layer_edge_presence_counts


def packed_row_offset_global(number_of_vertices: int, vertex_index_left: int) -> int:
	"""
	Return the starting packed edge index for all edges (vertex_index_left, j) with j>vertex_index_left
	in the global packed indexing scheme.

	@param number_of_vertices
		The number of vertices n.

	@param vertex_index_left
		The left endpoint vertex index i.

	@return
		The packed row offset for vertex i.
	"""
	return (
		vertex_index_left * (number_of_vertices - 1)
		- (vertex_index_left * (vertex_index_left - 1)) // 2
	)


def clear_all_incident_edge_counts_in_place(
	layer_edge_presence_counts: LayerEdgePresenceCounts,
	number_of_vertices: int,
	vertex_set_to_remove: Set[int]
) -> None:
	"""
	Zero out all edge counts incident to any vertex in vertex_set_to_remove.

	This mutates the LayerEdgePresenceCounts object in place. For each removed vertex v:
	- all edges (v, j) for j>v are in a contiguous packed range and are zeroed via a range operation
	- all edges (j, v) for j<v are scattered and are zeroed via individual operations

	@param layer_edge_presence_counts
		The LayerEdgePresenceCounts object to be mutated.

	@param number_of_vertices
		The number of vertices n.

	@param vertex_set_to_remove
		Set of vertex indices whose incident edges must be deleted from counts.

	@return
		None.
	"""
	for vertex_index in vertex_set_to_remove:
		packed_range_start: int = packed_row_offset_global(number_of_vertices=number_of_vertices, vertex_index_left=vertex_index)
		packed_range_end_exclusive: int = packed_range_start + (number_of_vertices - vertex_index - 1)
		layer_edge_presence_counts.set_edge_count_range_to_zero(
			packed_edge_index_start_inclusive=packed_range_start,
			packed_edge_index_end_exclusive=packed_range_end_exclusive
		)

		for earlier_vertex_index in range(vertex_index):
			packed_edge_index: int = (
				packed_row_offset_global(number_of_vertices=number_of_vertices, vertex_index_left=earlier_vertex_index)
				+ (vertex_index - earlier_vertex_index - 1)
			)
			layer_edge_presence_counts.set_edge_count_to_zero(packed_edge_index=packed_edge_index)


def is_exact_recovery_of_true_clique(detected_component: Set[int], true_clique_vertex_list: List[int]) -> bool:
	"""
	Check whether detected_component equals the set of vertices in true_clique_vertex_list.

	@param detected_component
		Set of vertex indices returned by the algorithm for one detected component.

	@param true_clique_vertex_list
		List of vertex indices defining one true clique.

	@return
		True iff detected_component and the true clique contain exactly the same vertices.
	"""
	if len(detected_component) != len(true_clique_vertex_list):
		return False
	for vertex_index in true_clique_vertex_list:
		if vertex_index not in detected_component:
			return False
	return True


def deduplicate_detected_components_by_vertex_set(detected_components: List[Set[int]]) -> List[Set[int]]:
	"""
	Remove duplicate components that have identical vertex sets.

	@param detected_components
		List of detected components (each a set of vertices).

	@return
		A list containing the same components but with duplicates removed, preserving first occurrence order.
	"""
	seen: Set[FrozenSet[int]] = set()
	unique_components: List[Set[int]] = []

	for component in detected_components:
		frozen_component: FrozenSet[int] = frozenset(component)
		if frozen_component in seen:
			continue
		seen.add(frozen_component)
		unique_components.append(component)

	return unique_components


def analyze_detection_against_ground_truth(
	multiplex_folder_name: str,
	detected_components: List[Set[int]],
	true_cliques: List[List[int]]
) -> None:
	"""
	Analyze detected cliques/components against ground-truth disjoint cliques, and persist results.

	This function:
	1) Computes all metrics listed in the experiment schema.
	2) Appends one CSV row to: ./experiment_results/python_results
	3) Prints the schema header (column names) on a single line AFTER writing the row.

	Definitions (notation):
	- True cliques are disjoint sets T_0, ..., T_{r-1}.
	- U_true := union of all true-clique vertices.
	- Detected cliques are sets D_0, ..., D_{q-1}.
	- For a detected clique D:
		* true_ids(D) := { i : D ∩ T_i ≠ ∅ }
		* has_imposters(D) iff D \ U_true ≠ ∅
		* fake clique: true_ids(D)=∅
		* merged clique: |true_ids(D)|≥2 (may also contain imposters)
		* poisoned clique: |true_ids(D)|=1 and has_imposters(D)
		* pure subset clique: |true_ids(D)|=1 and not has_imposters(D)
		  (equivalently: D ⊆ T_i for that unique i)

	Metrics (in output order):
	- test_network:
		The multiplex folder name, e.g. "160:1000:0.51:0.1:multiplex".
	- total_count_true_cliques:
		|{T_i}|.
	- total_count_detected_cliques:
		|{D_j}|.
	- exact_true_cliques_recovered_count:
		Count of i such that ∃j: D_j = T_i.
	- true_cliques_with_nonempty_subset_detected_count:
		Count of i such that ∃j: D_j is nonempty and D_j ⊆ T_i (pure subset).
	- fake_clique_count:
		Count of j such that D_j ∩ U_true = ∅.
	- merged_clique_count:
		Count of j such that D_j intersects at least two different true cliques.
	- poisened_clique_count:
		Count of j such that D_j intersects exactly one true clique and contains ≥1 imposter.
	- cleanly_fragmented_clique_count:
		Count of i such that:
			(a) there are at least two detected cliques intersecting T_i, and
			(b) every detected clique intersecting T_i is a pure subset of T_i, and
			(c) the union of those detected cliques equals exactly T_i.
	- poisened_fragmented_clique_count:
		Count of i such that:
			(a) there are at least two detected cliques intersecting T_i, and
			(b) at least one of those detected cliques is NOT a pure subset of T_i
				(i.e., it is merged and/or poisoned and/or contains imposters).
	- lost_actor_count:
		|U_true \ R_clean| where R_clean is the set of true actors that appear in at least one pure subset detected clique.
	- missing_actor_count:
		|U_true \ U_detected| where U_detected is the union of all detected cliques.
	- number_of_imposters:
		|U_detected \ U_true|.
	- prc_actor_recovery:
		|R_clean| / |U_true| (0 if |U_true|=0).
	- prc_actors_lost_single_clique:
		max_i ( |T_i \ R_clean| / |T_i| ) over i with |T_i|>0 (0 if no true cliques).
	- total_cliques_lost:
		Count of i such that T_i ∩ R_clean = ∅.
	- min_size_clique, min_size_clique_count:
		min_i |T_i| and its frequency.
	- max_size_clique, max_size_clique_count:
		max_i |T_i| and its frequency.
	- average_size_clique:
		(1/r) * sum_i |T_i| (0 if r=0).
	- average_size_clique_above_count:
		Count of i with |T_i| >= average_size_clique.
	- average_size_clique_below_count:
		Count of i with |T_i| < average_size_clique.
	- clique_sizes_count:
		Number of distinct sizes among { |T_i| }.
	- det_* analogues:
		Same statistics but over detected cliques {D_j}.

	@param multiplex_folder_name
		The folder name identifying the test network.

	@param detected_components
		List of detected cliques (sets of vertex indices).

	@param true_cliques
		List of ground-truth cliques; each clique is a list of vertex indices.

	@return
		None. Side effects: appends one CSV row; prints schema header line.
	"""
	true_clique_sets: List[Set[int]] = [set(clique_vertex_list) for clique_vertex_list in true_cliques]
	total_count_true_cliques: int = len(true_clique_sets)
	total_count_detected_cliques: int = len(detected_components)

	union_of_true_vertices: Set[int] = set()
	for true_set in true_clique_sets:
		union_of_true_vertices |= true_set

	union_of_detected_vertices: Set[int] = set()
	for component in detected_components:
		union_of_detected_vertices |= component

	true_vertex_to_true_clique_id: Dict[int, int] = {}
	for true_clique_id, true_set in enumerate(true_clique_sets):
		for vertex_index in true_set:
			true_vertex_to_true_clique_id[vertex_index] = true_clique_id

	exact_true_cliques_recovered_count: int = 0
	for true_set in true_clique_sets:
		found_exact: bool = False
		for component in detected_components:
			if component == true_set:
				found_exact = True
				break
		if found_exact:
			exact_true_cliques_recovered_count += 1

	def detected_clique_true_ids_and_imposters(component: Set[int]) -> Tuple[Set[int], bool]:
		true_ids: Set[int] = set()
		has_imposters: bool = False
		for v in component:
			if v in true_vertex_to_true_clique_id:
				true_ids.add(true_vertex_to_true_clique_id[v])
			else:
				has_imposters = True
		return true_ids, has_imposters

	fake_clique_count: int = 0
	merged_clique_count: int = 0
	poisened_clique_count: int = 0

	recovered_clean_vertices: Set[int] = set()

	for component in detected_components:
		if len(component) == 0:
			continue

		true_ids, has_imposters = detected_clique_true_ids_and_imposters(component=component)

		if len(true_ids) == 0:
			fake_clique_count += 1
			continue

		if len(true_ids) >= 2:
			merged_clique_count += 1
			continue

		if has_imposters:
			poisened_clique_count += 1
			continue

		for v in component:
			recovered_clean_vertices.add(v)

	true_cliques_with_nonempty_subset_detected_count: int = 0
	for true_clique_id, true_set in enumerate(true_clique_sets):
		found_subset: bool = False
		for component in detected_components:
			if len(component) == 0:
				continue
			true_ids, has_imposters = detected_clique_true_ids_and_imposters(component=component)
			if has_imposters:
				continue
			if len(true_ids) == 1 and next(iter(true_ids)) == true_clique_id:
				found_subset = True
				break
		if found_subset:
			true_cliques_with_nonempty_subset_detected_count += 1

	missing_actor_count: int = 0
	for v in union_of_true_vertices:
		if v not in union_of_detected_vertices:
			missing_actor_count += 1

	number_of_imposters: int = 0
	for v in union_of_detected_vertices:
		if v not in union_of_true_vertices:
			number_of_imposters += 1

	lost_actor_count: int = 0
	for v in union_of_true_vertices:
		if v not in recovered_clean_vertices:
			lost_actor_count += 1

	prc_actor_recovery: float = 0.0
	if len(union_of_true_vertices) > 0:
		prc_actor_recovery = float(len(recovered_clean_vertices)) / float(len(union_of_true_vertices))

	prc_actors_lost_single_clique: float = 0.0
	total_cliques_lost: int = 0
	for true_set in true_clique_sets:
		if len(true_set) == 0:
			continue
		recovered_in_this: int = 0
		for v in true_set:
			if v in recovered_clean_vertices:
				recovered_in_this += 1
		if recovered_in_this == 0:
			total_cliques_lost += 1
		lost_fraction: float = float(len(true_set) - recovered_in_this) / float(len(true_set))
		if lost_fraction > prc_actors_lost_single_clique:
			prc_actors_lost_single_clique = lost_fraction

	cleanly_fragmented_clique_count: int = 0
	poisened_fragmented_clique_count: int = 0

	for true_clique_id, true_set in enumerate(true_clique_sets):
		intersecting_components: List[Set[int]] = []
		for component in detected_components:
			if len(component) == 0:
				continue
			has_intersection: bool = False
			for v in component:
				if v in true_set:
					has_intersection = True
					break
			if has_intersection:
				intersecting_components.append(component)

		if len(intersecting_components) < 2:
			continue

		all_pure: bool = True
		union_parts: Set[int] = set()

		for component in intersecting_components:
			true_ids, has_imposters = detected_clique_true_ids_and_imposters(component=component)
			is_pure_subset_of_this: bool = (not has_imposters) and (len(true_ids) == 1) and (next(iter(true_ids)) == true_clique_id)
			if not is_pure_subset_of_this:
				all_pure = False
				break
			union_parts |= component

		if all_pure and union_parts == true_set:
			cleanly_fragmented_clique_count += 1
		else:
			poisened_fragmented_clique_count += 1

	def size_stats(values: List[int]) -> Tuple[int, int, int, int, float, int, int, int]:
		if len(values) == 0:
			return 0, 0, 0, 0, 0.0, 0, 0, 0
		mn: int = min(values)
		mx: int = max(values)
		mn_c: int = 0
		mx_c: int = 0
		for x in values:
			if x == mn:
				mn_c += 1
			if x == mx:
				mx_c += 1
		avg: float = float(sum(values)) / float(len(values))
		above_eq: int = 0
		below: int = 0
		for x in values:
			if float(x) < avg:
				below += 1
			else:
				above_eq += 1
		return mn, mn_c, mx, mx_c, avg, above_eq, below, len(set(values))

	true_sizes: List[int] = [len(s) for s in true_clique_sets]
	(min_size_clique, min_size_clique_count, max_size_clique, max_size_clique_count,
	 average_size_clique, average_size_clique_above_count, average_size_clique_below_count,
	 clique_sizes_count) = size_stats(true_sizes)

	det_sizes: List[int] = [len(s) for s in detected_components]
	(det_min_size_clique, det_min_size_clique_count, det_max_size_clique, det_max_size_clique_count,
	 det_average_size_clique, det_average_size_clique_above_count, det_average_size_clique_below_count,
	 det_clique_sizes_count) = size_stats(det_sizes)

	header_fields: List[str] = [
		"test_network",
		"total_count_true_cliques",
		"total_count_detected_cliques",
		"exact_true_cliques_recovered_count",
		"true_cliques_with_nonempty_subset_detected_count",
		"fake_clique_count",
		"merged_clique_count",
		"poisened_clique_count",
		"cleanly_fragmented_clique_count",
		"poisened_fragmented_clique_count",
		"lost_actor_count",
		"missing_actor_count",
		"number_of_imposters",
		"prc_actor_recovery",
		"prc_actors_lost_single_clique",
		"total_cliques_lost",
		"min_size_clique",
		"min_size_clique_count",
		"max_size_clique",
		"max_size_clique_count",
		"average_size_clique",
		"average_size_clique_above_count",
		"average_size_clique_below_count",
		"clique_sizes_count",
		"det_min_size_clique",
		"det_min_size_clique_count",
		"det_max_size_clique",
		"det_max_size_clique_count",
		"det_average_size_clique",
		"det_average_size_clique_above_count",
		"det_average_size_clique_below_count",
		"det_clique_sizes_count"
	]

	row_values: List[str] = [
		str(multiplex_folder_name),
		str(total_count_true_cliques),
		str(total_count_detected_cliques),
		str(exact_true_cliques_recovered_count),
		str(true_cliques_with_nonempty_subset_detected_count),
		str(fake_clique_count),
		str(merged_clique_count),
		str(poisened_clique_count),
		str(cleanly_fragmented_clique_count),
		str(poisened_fragmented_clique_count),
		str(lost_actor_count),
		str(missing_actor_count),
		str(number_of_imposters),
		str(prc_actor_recovery),
		str(prc_actors_lost_single_clique),
		str(total_cliques_lost),
		str(min_size_clique),
		str(min_size_clique_count),
		str(max_size_clique),
		str(max_size_clique_count),
		str(average_size_clique),
		str(average_size_clique_above_count),
		str(average_size_clique_below_count),
		str(clique_sizes_count),
		str(det_min_size_clique),
		str(det_min_size_clique_count),
		str(det_max_size_clique),
		str(det_max_size_clique_count),
		str(det_average_size_clique),
		str(det_average_size_clique_above_count),
		str(det_average_size_clique_below_count),
		str(det_clique_sizes_count)
	]

	results_dir: str = os.path.join(os.getcwd(), "experiment_results")
	os.makedirs(results_dir, exist_ok=True)
	results_path: str = os.path.join(results_dir, "python_results_algo_performance")

	write_header: bool = not os.path.exists(results_path)

	with open(results_path, "a", encoding="utf-8") as out_handle:
		if write_header:
			out_handle.write(",".join(header_fields) + "\n")
		out_handle.write(",".join(row_values) + "\n")

	print(" ".join([f"{k}:{v}" for (k, v) in zip(header_fields, row_values)]))



def master_component_extraction_with_iterative_edge_deletion(
	number_of_vertices: int,
	layer_edge_presence_counts: LayerEdgePresenceCounts,
	minimum_layer_count_threshold: int
) -> List[Set[int]]:
	"""
	Iteratively extract components by running the base pipeline at decreasing size scales.

	Algorithm:
	- set current_target_size = number_of_vertices // 2
	- while current_target_size > 5:
		- set core_degree_threshold = max(4, ceil(current_target_size / 2))
		- set triangle_support_threshold = max(2, core_degree_threshold - 1)
		- run base pipeline and obtain components
		- if any components returned:
			- append them to final output
			- delete all edges incident to any vertex that appeared in any returned component (mutating counts)
		- halve current_target_size

	@param number_of_vertices
		The number of vertices n in the multiplex.

	@param layer_edge_presence_counts
		Counts per packed edge index of how many layers contain that edge. This object is mutated in place.

	@param minimum_layer_count_threshold
		k-threshold used to build aggregated edges (keep edge iff count >= k).

	@return
		A list of detected components (sets of vertex indices), possibly with duplicates (deduplicate separately if needed).
	"""
	assert number_of_vertices >= 20

	detected_components: List[Set[int]] = []

	current_target_size: int = number_of_vertices // 2
	while current_target_size > 5:
		core_degree_threshold: int = (current_target_size + 1) // 2
		if core_degree_threshold < 4:
			core_degree_threshold = 4

		triangle_support_threshold: int = core_degree_threshold - 1
		if triangle_support_threshold < 2:
			triangle_support_threshold = 2

		components: List[Set[int]] = GraphComponentExtractionAlgorithms.connected_components_after_threshold_and_pruning(
			number_of_vertices=number_of_vertices,
			layer_edge_presence_counts=layer_edge_presence_counts,
			minimum_layer_count_threshold=minimum_layer_count_threshold,
			minimum_core_degree_threshold=core_degree_threshold,
			minimum_triangle_support_threshold=triangle_support_threshold
		)

		if len(components) > 0:
			for component in components:
				detected_components.append(component)

			vertices_to_remove: Set[int] = set()
			for component in components:
				for vertex_index in component:
					vertices_to_remove.add(vertex_index)

			clear_all_incident_edge_counts_in_place(
				layer_edge_presence_counts=layer_edge_presence_counts,
				number_of_vertices=number_of_vertices,
				vertex_set_to_remove=vertices_to_remove
			)

		current_target_size = current_target_size // 2

	return detected_components


def run_experiment_suite_over_multiplex_folders() -> None:
	"""
	Run the full experiment suite over all multiplex folders under ./clique_detection_test_networks.

	For each multiplex folder:
	- load all packed layers
	- flatten to per-edge layer counts
	- run master component extraction
	- load true cliques
	- compute boolean exact-recovery checks and print detailed analysis metrics
	- print timing breakdown

	@param
		None.

	@return
		None. Prints results to stdout.
	"""
	minimum_layer_count_threshold: int = 4
	count_storage_chunk_size_in_edges: int = 1 << 20

	base_directory_path: str = os.path.join(os.getcwd(), "clique_detection_test_networks")
	multiplex_loader: MultiplexNetworkFolderLoader = MultiplexNetworkFolderLoader(base_directory_path=base_directory_path)

	multiplex_folders: List[Tuple[str, str, int, int, float, float]] = multiplex_loader.list_all_multiplex_folders()
	if len(multiplex_folders) == 0:
		print("No multiplex folders found in test_networks")
		return

	for (multiplex_folder_name, multiplex_folder_path, seed_value, number_of_vertices, probability_true_positive, probability_false_positive) in multiplex_folders:
		print("===============================================")
		print(f"multiplex_folder={multiplex_folder_name}")
		print(f"parsed_seed={seed_value} parsed_network_size={number_of_vertices} parsed_proba_true_pos={probability_true_positive} parsed_proba_false_pos={probability_false_positive}")

		start_load_time_seconds: float = time.perf_counter()
		packed_layers: List[SymmetricPackedAdjacencyLayer] = multiplex_loader.load_packed_layers_from_folder(
			multiplex_folder_path=multiplex_folder_path,
			number_of_vertices=number_of_vertices,
			number_of_layers=10
		)
		end_load_time_seconds: float = time.perf_counter()
		load_layers_elapsed_seconds: float = end_load_time_seconds - start_load_time_seconds

		start_flatten_time_seconds: float = time.perf_counter()
		layer_edge_presence_counts: LayerEdgePresenceCounts = flatten_packed_layers_into_edge_presence_counts(
			packed_layers=packed_layers,
			chunk_size_in_edges=count_storage_chunk_size_in_edges
		)
		end_flatten_time_seconds: float = time.perf_counter()
		flatten_elapsed_seconds: float = end_flatten_time_seconds - start_flatten_time_seconds

		start_algorithm_time_seconds: float = time.perf_counter()
		detected_components_all: List[Set[int]] = master_component_extraction_with_iterative_edge_deletion(
			number_of_vertices=number_of_vertices,
			layer_edge_presence_counts=layer_edge_presence_counts,
			minimum_layer_count_threshold=minimum_layer_count_threshold
		)
		detected_components: List[Set[int]] = deduplicate_detected_components_by_vertex_set(
			detected_components=detected_components_all
		)
		end_algorithm_time_seconds: float = time.perf_counter()
		algorithm_elapsed_seconds: float = end_algorithm_time_seconds - start_algorithm_time_seconds

		start_true_clique_load_time_seconds: float = time.perf_counter()
		true_cliques: List[List[int]] = multiplex_loader.load_true_clique_vertex_lists_from_folder(
			multiplex_folder_path=multiplex_folder_path
		)
		end_true_clique_load_time_seconds: float = time.perf_counter()
		true_cliques_load_elapsed_seconds: float = end_true_clique_load_time_seconds - start_true_clique_load_time_seconds

		start_compare_time_seconds: float = time.perf_counter()


		analyze_detection_against_ground_truth(
			multiplex_folder_name=multiplex_folder_name,
			detected_components=detected_components,
			true_cliques=true_cliques
		)

		end_compare_time_seconds: float = time.perf_counter()
		compare_elapsed_seconds: float = end_compare_time_seconds - start_compare_time_seconds

		# ----------------------------
		# Timing summary (append + print schema)
		# ----------------------------
		results_dir: str = os.path.join(os.getcwd(), "experiment_results")
		os.makedirs(results_dir, exist_ok=True)
		time_path: str = os.path.join(results_dir, "python_time_performance")

		time_header_fields: List[str] = [
			"test_network",
			"timing_load_layers_seconds",
			"timing_flatten_seconds",
			"timing_algorithm_seconds",
			"timing_load_true_cliques_seconds",
			"timing_compare_seconds"
		]

		time_row_values: List[str] = [
			str(multiplex_folder_name),
			str(load_layers_elapsed_seconds),
			str(flatten_elapsed_seconds),
			str(algorithm_elapsed_seconds),
			str(true_cliques_load_elapsed_seconds),
			str(compare_elapsed_seconds)
		]

		write_time_header: bool = not os.path.exists(time_path)
		with open(time_path, "a", encoding="utf-8") as out_handle:
			if write_time_header:
				out_handle.write(",".join(time_header_fields) + "\n")
			out_handle.write(",".join(time_row_values) + "\n")

		print(",".join(time_header_fields))


def load_packed_layers_from_network_csv_edges() -> tuple[int, list[SymmetricPackedAdjacencyLayer]]:
	"""
	Load the cs_department-style multiplex edge list from ./network.csv/edges.csv into packed symmetric layers.

	Expected CSV header:
		source,target,weight,layer

	Assumptions:
	- undirected simple edges listed once (typically with source < target)
	- node ids are nonnegative integers
	- layer ids are positive integers (1..L)

	@return
		(number_of_vertices, packed_layers) where packed_layers[layer_index] is a SymmetricPackedAdjacencyLayer.
	"""
	base_dir: str = os.path.dirname(os.path.abspath(__file__))
	edges_csv_path: str = os.path.join(base_dir, "network.csv", "edges.csv")

	edge_triples: list[tuple[int, int, int]] = []
	max_vertex: int = -1
	max_layer_id: int = 0

	with open(edges_csv_path, "r", encoding="utf-8") as file_handle:
		_ = file_handle.readline()
		for line in file_handle:
			stripped_line: str = line.strip()
			if stripped_line == "":
				continue
			source_str, target_str, _weight_str, layer_str = stripped_line.split(",", 3)
			u: int = int(source_str)
			v: int = int(target_str)
			layer_id: int = int(layer_str)
			if u > v:
				u, v = v, u
			assert u >= 0
			assert v >= 0
			assert u != v
			assert layer_id >= 1

			edge_triples.append((u, v, layer_id))

			if v > max_vertex:
				max_vertex = v
			if layer_id > max_layer_id:
				max_layer_id = layer_id

	assert max_vertex >= 0
	assert max_layer_id >= 1

	number_of_vertices: int = max_vertex + 1
	number_of_layers: int = max_layer_id

	packed_layers: list[SymmetricPackedAdjacencyLayer] = []
	for _ in range(number_of_layers):
		packed_layers.append(SymmetricPackedAdjacencyLayer(number_of_vertices=number_of_vertices))

	for (u, v, layer_id) in edge_triples:
		layer_index: int = layer_id - 1
		assert 0 <= layer_index < number_of_layers
		layer_object: SymmetricPackedAdjacencyLayer = packed_layers[layer_index]
		packed_edge_index: int = layer_object.packed_edge_index(vertex_index_left=u, vertex_index_right=v)
		layer_object.set_edge_present_at_index(packed_edge_index=packed_edge_index)

	return number_of_vertices, packed_layers


def run_experiment_over_empirical_ml_network() -> tuple[int, list[SymmetricPackedAdjacencyLayer], list[set[int]]]:
	"""
	Run the component-extraction algorithm on the empirical cs_department multiplex loaded from ./network.csv/edges.csv.

	@return
		(number_of_vertices, packed_layers, detected_components_deduplicated)
	"""
	minimum_layer_count_threshold: int = 2
	count_storage_chunk_size_in_edges: int = 1 << 20

	(number_of_vertices, packed_layers) = load_packed_layers_from_network_csv_edges()

	layer_edge_presence_counts: LayerEdgePresenceCounts = flatten_packed_layers_into_edge_presence_counts(
		packed_layers=packed_layers,
		chunk_size_in_edges=count_storage_chunk_size_in_edges
	)

	detected_components_all: list[set[int]] = master_component_extraction_with_iterative_edge_deletion(
		number_of_vertices=number_of_vertices,
		layer_edge_presence_counts=layer_edge_presence_counts,
		minimum_layer_count_threshold=minimum_layer_count_threshold
	)

	detected_components: list[set[int]] = deduplicate_detected_components_by_vertex_set(
		detected_components=detected_components_all
	)

	return number_of_vertices, packed_layers, detected_components


def unpack_packed_edge_index(number_of_vertices: int, packed_edge_index: int) -> tuple[int, int]:
	"""
	Inverse of the global packed indexing: k -> (i,j) with 0 <= i < j < n.
	"""
	low: int = 0
	high: int = number_of_vertices - 2

	while low < high:
		mid: int = (low + high + 1) // 2
		if packed_row_offset_global(number_of_vertices=number_of_vertices, vertex_index_left=mid) <= packed_edge_index:
			low = mid
		else:
			high = mid - 1

	i: int = low
	row_start: int = packed_row_offset_global(number_of_vertices=number_of_vertices, vertex_index_left=i)
	j: int = i + 1 + (packed_edge_index - row_start)
	assert 0 <= i < j < number_of_vertices
	return i, j
def plot_detected_cliques_on_empirical_ml_network(
	output_figure_path: str = "experiment_results/empirical_ml_network_detected_cliques.png",
	output_grouped_figure_path: str = "experiment_results/empirical_ml_network_detected_cliques_grouped.png",
	max_colored_cliques: int = 10,
	layout_seed: int = 1
) -> tuple[list[set[int]], str, str]:
	"""
	Build a single MultiGraph from the multiplex (one edge per (layer,u,v)).
	1) Plot with a standard spring layout: edges grey (slightly darker), nodes colored by detected clique membership.
	2) Plot with a grouped layout: detected cliques are pulled into visually separated clusters.

	@return
		(detected_components, output_figure_path, output_grouped_figure_path)
	"""
	import math
	import random
	import matplotlib.pyplot as plt
	import networkx as nx

	(number_of_vertices, packed_layers, detected_components) = run_experiment_over_empirical_ml_network()

	G: nx.MultiGraph = nx.MultiGraph()
	G.add_nodes_from(range(number_of_vertices))

	for layer_index, layer in enumerate(packed_layers):
		for word_index, packed_word in enumerate(layer.packed_bit_words):
			base_packed_edge_index: int = word_index * 64
			word_value: int = packed_word
			while word_value != 0:
				least_significant_set_bit: int = word_value & -word_value
				bit_position: int = least_significant_set_bit.bit_length() - 1
				packed_edge_index: int = base_packed_edge_index + bit_position
				if packed_edge_index < layer.number_of_possible_edges:
					(u, v) = unpack_packed_edge_index(
						number_of_vertices=number_of_vertices,
						packed_edge_index=packed_edge_index
					)
					G.add_edge(u, v, key=layer_index)
				word_value = word_value & (word_value - 1)

	palette: list[str] = [
		"tab:red",
		"tab:blue",
		"tab:green",
		"tab:orange",
		"tab:purple",
		"tab:brown",
		"tab:pink",
		"tab:olive",
		"tab:cyan",
		"gold"
	]

	sorted_cliques: list[set[int]] = sorted(detected_components, key=len, reverse=True)
	cliques_to_color: list[set[int]] = sorted_cliques[:max_colored_cliques]

	vertex_to_clique_id: list[int] = [-1] * number_of_vertices
	for clique_id, clique in enumerate(cliques_to_color):
		for v in clique:
			if vertex_to_clique_id[v] == -1:
				vertex_to_clique_id[v] = clique_id

	node_colors: list[str] = []
	for v in range(number_of_vertices):
		clique_id: int = vertex_to_clique_id[v]
		if clique_id == -1:
			node_colors.append("black")
		else:
			node_colors.append(palette[clique_id % len(palette)])

	edge_colors: list[str] = ["dimgray"] * G.number_of_edges()

	pos: dict[int, tuple[float, float]] = nx.spring_layout(G, seed=layout_seed)

	plt.figure(figsize=(14, 10))
	nx.draw_networkx_edges(G, pos, edge_color=edge_colors, width=0.7, alpha=0.50)
	nx.draw_networkx_nodes(G, pos, node_color=node_colors, node_size=55, linewidths=0.0, alpha=0.95)
	plt.axis("off")

	output_dir: str = os.path.dirname(output_figure_path)
	if output_dir != "":
		os.makedirs(output_dir, exist_ok=True)

	plt.savefig(output_figure_path, dpi=300, bbox_inches="tight")
	plt.close()

	rng: random.Random = random.Random(layout_seed)

	multiplicity: dict[tuple[int, int], int] = {}
	for (u, v, _k) in G.edges(keys=True):
		if u > v:
			u, v = v, u
		key: tuple[int, int] = (u, v)
		if key in multiplicity:
			multiplicity[key] += 1
		else:
			multiplicity[key] = 1

	G2: nx.Graph = nx.Graph()
	G2.add_nodes_from(range(number_of_vertices))

	base_edge_weight: float = 1.0
	for (u, v), m in multiplicity.items():
		G2.add_edge(u, v, weight=base_edge_weight * float(m))

	anchor_nodes: list[str] = []
	for clique_id in range(len(cliques_to_color)):
		anchor_nodes.append(f"__anchor__{clique_id}")
	G2.add_nodes_from(anchor_nodes)

	radius: float = 10.0
	centers: list[tuple[float, float]] = []
	m: int = max(1, len(cliques_to_color))
	for clique_id in range(len(cliques_to_color)):
		theta: float = (2.0 * math.pi * float(clique_id)) / float(m)
		centers.append((radius * math.cos(theta), radius * math.sin(theta)))

	pos_init: dict[object, tuple[float, float]] = {}
	for clique_id, anchor in enumerate(anchor_nodes):
		pos_init[anchor] = centers[clique_id]

	clique_hub_weight: float = 250.0
	for clique_id, clique in enumerate(cliques_to_color):
		(cx, cy) = centers[clique_id]
		anchor: str = anchor_nodes[clique_id]
		for v in clique:
			jx: float = (rng.random() - 0.5) * 0.4
			jy: float = (rng.random() - 0.5) * 0.4
			pos_init[v] = (cx + jx, cy + jy)
			G2.add_edge(v, anchor, weight=clique_hub_weight)

	for v in range(number_of_vertices):
		if v not in pos_init:
			ang: float = rng.random() * 2.0 * math.pi
			r: float = radius * 1.8 + rng.random() * 2.0
			pos_init[v] = (r * math.cos(ang), r * math.sin(ang))

	pos_grouped: dict[object, tuple[float, float]] = nx.spring_layout(
		G2,
		seed=layout_seed,
		pos=pos_init,
		fixed=anchor_nodes,
		weight="weight",
		iterations=800
	)

	pos_grouped_clean: dict[int, tuple[float, float]] = {}
	for v in range(number_of_vertices):
		pos_grouped_clean[v] = pos_grouped[v]

	plt.figure(figsize=(14, 10))
	nx.draw_networkx_edges(G, pos_grouped_clean, edge_color=edge_colors, width=0.7, alpha=0.50)
	nx.draw_networkx_nodes(G, pos_grouped_clean, node_color=node_colors, node_size=55, linewidths=0.0, alpha=0.95)
	plt.axis("off")

	output_grouped_dir: str = os.path.dirname(output_grouped_figure_path)
	if output_grouped_dir != "":
		os.makedirs(output_grouped_dir, exist_ok=True)

	plt.savefig(output_grouped_figure_path, dpi=300, bbox_inches="tight")
	plt.close()

	return detected_components, output_figure_path, output_grouped_figure_path


def main() -> None:
	"""
	Program entrypoint.

	@param
		None.

	@return
		None. Runs run_experiment_suite_over_multiplex_folders().
	"""
	run_experiment_suite_over_multiplex_folders()


if __name__ == "__main__":
	plot_detected_cliques_on_empirical_ml_network()
